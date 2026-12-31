package kr.devcourse.chzzk.live;

import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import kr.devcourse.chzzk.live.CloudflareTurnClient.TurnServer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * 라이브마다 TURN 자격 증명 하나를 발급해 방송자와 시청자가 함께 쓰게 하고, 라이브가 끝나면 무효로 만든다(ADR 0007).
 * 비로그인 시청자가 아무리 물어도 발급은 "방송 중인 라이브 수"만큼만 일어나고, 새어 나간 자격 증명도 방송이 끝나면 쓸 수 없다.
 * 클러스터 모드에서는 인스턴스마다 따로 쥔다. 인스턴스가 사라지면 그 자격 증명은 수명이 다할 때 만료된다.
 */
@Component
class TurnCredentials {

    /**
     * 내줄 TURN 서버와, 받은 쪽이 늦어도 이때까지는 새로 받아 ICE 를 다시 시작해야 하는 시간.
     * 만료된 자격 증명으로는 중계 연장(Refresh)이 거절돼 연결이 끊기기 때문이다.
     */
    record Grant(TurnServer server, Duration refreshAfter) {
    }

    /** 한 라이브의 자격 증명. 필드는 이 객체를 잠그고 읽고 쓴다. */
    private static final class Slot {
        private TurnServer current;
        private Instant expiresAt;
        /** 지금까지 발급한 이름 모두: 교체 전 것도 만료 전이면 쓸 수 있으므로 끝날 때 함께 무효로 만든다. */
        private final List<String> usernames = new ArrayList<>();
        private boolean closed;
    }

    /** 실패한 뒤 다시 묻기까지 쉬는 시간. 장애 중에 시청자마다 제한 시간을 다 기다리지 않게 한다. */
    private static final Duration FAILURE_PAUSE = Duration.ofSeconds(30);

    /** 무효화가 실패했을 때 다시 하기까지 쉬는 시간들. 다 써도 안 되면 수명이 다할 때까지 남는다. */
    private static final List<Duration> REVOKE_PAUSES =
            List.of(Duration.ofSeconds(5), Duration.ofSeconds(30), Duration.ofMinutes(2));

    /** 무효화 재시도 사이의 기다림. 테스트가 실제로 기다리지 않게 바꿔 끼운다. */
    @FunctionalInterface
    interface Pause {
        void sleep(Duration duration) throws InterruptedException;
    }

    private static final Logger log = LoggerFactory.getLogger(TurnCredentials.class);

    private final TurnSettings settings;
    private final CloudflareTurnClient client;
    private final InstantSource clock;
    private final Pause pause;
    private final Map<Long, Slot> slots = new ConcurrentHashMap<>();
    private volatile Instant pausedUntil = Instant.MIN;

    /** 스프링이 쓰는 생성자: 시스템 시계와 실제 기다림. */
    @Autowired
    TurnCredentials(TurnSettings settings, CloudflareTurnClient client) {
        this(settings, client, InstantSource.system(), Thread::sleep);
    }

    /** 테스트가 시계와 기다림을 넣는 생성자. */
    TurnCredentials(TurnSettings settings, CloudflareTurnClient client, InstantSource clock, Pause pause) {
        this.settings = settings;
        this.client = client;
        this.clock = clock;
        this.pause = pause;
    }

    /** 이 라이브의 자격 증명. 꺼져 있거나 발급에 실패하면 비어 있다(예외를 내지 않는다). 방송 중인지는 부르는 쪽이 확인한다. */
    Optional<Grant> forLive(Long liveId) {
        if (!settings.enabled()) {
            return Optional.empty();
        }
        Slot slot = slots.computeIfAbsent(liveId, id -> new Slot());
        // 같은 라이브의 첫 요청이 겹치면 하나만 발급하고 나머지는 그 결과를 쓴다. 다른 라이브는 기다리지 않는다
        synchronized (slot) {
            if (slot.closed) {
                return Optional.empty();
            }
            // 수명이 절반 남으면 바꾼다: 누구에게 언제 내주든 절반은 남아 있어, 양쪽이 같은 주기로 갱신해도 만료 전이다
            if (slot.current == null || remaining(slot).compareTo(settings.ttl().dividedBy(2)) <= 0) {
                renew(slot);
            }
            if (slot.current == null || !remaining(slot).isPositive()) {
                return Optional.empty();
            }
            Duration half = settings.ttl().dividedBy(2);
            Duration usable = remaining(slot).compareTo(half) < 0 ? remaining(slot) : half;
            return Optional.of(new Grant(slot.current, usable.multipliedBy(9).dividedBy(10)));
        }
    }

    private Duration remaining(Slot slot) {
        return Duration.between(clock.instant(), slot.expiresAt);
    }

    private void renew(Slot slot) {
        // 만료 시각은 요청하기 전 시각으로 잰다: 응답이 늦은 만큼 실제보다 길게 잡지 않는다
        Instant requestedAt = clock.instant();
        if (requestedAt.isBefore(pausedUntil)) {
            return;
        }
        try {
            slot.current = client.generate();
            slot.expiresAt = requestedAt.plus(settings.ttl());
            slot.usernames.add(slot.current.username());
        } catch (RuntimeException e) {
            pausedUntil = clock.instant().plus(FAILURE_PAUSE);
            // 예외 메시지는 남기지 않는다: 헤더 값이 틀렸다는 예외는 토큰을 그대로 담는다
            log.warn("TURN 자격 증명을 받지 못해 STUN 만으로 연결합니다: {}", e.getClass().getSimpleName());
        }
    }

    /** 이 라이브의 자격 증명을 모두 무효로 만든다. 밖으로 나가는 호출이라 부르는 쪽(종료 알림)을 기다리게 하지 않고 뒤에서 한다. */
    void revoke(Long liveId) {
        Slot slot = slots.remove(liveId);
        if (slot != null) {
            Thread.startVirtualThread(() -> revokeAll(liveId, slot));
        }
    }

    private void revokeAll(Long liveId, Slot slot) {
        List<String> remaining;
        // 발급 중이면 잠금이 풀릴 때까지 기다렸다가 그 자격 증명까지 무효로 만든다.
        // 재시도하며 쉬는 동안에는 잠그지 않는다: 같은 자리를 기다리던 요청이 몇 분씩 묶이지 않게 한다
        synchronized (slot) {
            slot.closed = true;
            remaining = new ArrayList<>(slot.usernames);
        }
        try {
            remaining.removeIf(this::revoked);
            for (Duration wait : REVOKE_PAUSES) {
                if (remaining.isEmpty()) {
                    return;
                }
                pause.sleep(wait);
                remaining.removeIf(this::revoked);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        if (!remaining.isEmpty()) {
            log.warn("라이브 {} 의 TURN 자격 증명 {}개를 무효로 만들지 못했습니다. 수명이 다하면 만료됩니다", liveId, remaining.size());
        }
    }

    private boolean revoked(String username) {
        try {
            client.revoke(username);
            return true;
        } catch (RuntimeException e) {
            // 메시지는 남기지 않는다(renew 와 같은 이유). 끝내 실패하면 revokeAll 이 라이브 번호와 함께 알린다
            log.debug("TURN 자격 증명 무효화를 다시 시도합니다: {}", e.getClass().getSimpleName());
            return false;
        }
    }
}
