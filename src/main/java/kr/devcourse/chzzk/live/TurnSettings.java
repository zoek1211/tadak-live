package kr.devcourse.chzzk.live;

import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Cloudflare Realtime TURN 키 설정. 키 ID 와 토큰이 둘 다 있을 때만 중계가 켜지고, 없으면 STUN 만으로 동작한다(ADR 0006).
 * 이 설정은 여기서만 읽는다: 자격 증명 발급과 처리방침의 중계 서버 안내(legal)가 같은 빈을 봐서 서로 어긋나지 않는다.
 */
@Component
public class TurnSettings {

    /** Cloudflare 가 받는 자격 증명 수명의 한도(문서의 FAQ). */
    private static final Duration MAX_TTL = Duration.ofHours(48);

    private static final Logger log = LoggerFactory.getLogger(TurnSettings.class);

    private final String keyId;
    private final String apiToken;
    private final Duration ttl;

    /**
     * @param keyId    TURN 키 ID(chzzk.turn.key-id)
     * @param apiToken TURN 키의 비밀 토큰(chzzk.turn.api-token). 화면·로그·응답에 절대 내보내지 않는다
     * @param ttl      발급할 자격 증명의 수명(chzzk.turn.credential-ttl)
     */
    TurnSettings(@Value("${chzzk.turn.key-id:}") String keyId,
                 @Value("${chzzk.turn.api-token:}") String apiToken,
                 @Value("${chzzk.turn.credential-ttl:6h}") Duration ttl) {
        if (ttl.compareTo(Duration.ofSeconds(1)) < 0 || ttl.compareTo(MAX_TTL) > 0) {
            throw new IllegalStateException("chzzk.turn.credential-ttl 은 1초 이상 48시간 이하여야 합니다");
        }
        // 비밀 값을 붙여 넣을 때 끝에 딸려 온 줄바꿈·공백은 뺀다
        this.keyId = keyId.strip();
        this.apiToken = apiToken.strip();
        this.ttl = ttl;
        if (this.keyId.isEmpty() != this.apiToken.isEmpty()) {
            // 기동을 막지 않는다: 중계는 보조 수단이라 설정 실수로 서비스 전체가 멈추면 안 된다
            log.warn("TURN 키 ID 와 토큰 중 하나만 있어 중계를 끕니다. 둘 다 설정하세요");
        }
    }

    /** 중계를 쓰면 true. 이때 라이브 영상이 Cloudflare 중계 서버를 거칠 수 있다. */
    public boolean enabled() {
        return !keyId.isEmpty() && !apiToken.isEmpty();
    }

    String keyId() {
        return keyId;
    }

    String apiToken() {
        return apiToken;
    }

    Duration ttl() {
        return ttl;
    }
}
