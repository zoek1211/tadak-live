package kr.devcourse.chzzk.live;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

/** 라이브별 TURN 자격 증명의 재사용·교체·실패·무효화를 가짜 Cloudflare 서버와 멈춘 시계로 확인한다. */
@ExtendWith(OutputCaptureExtension.class)
class TurnCredentialsTest {

    static final Duration TTL = Duration.ofHours(6);

    final FakeCloudflareTurn cloudflare = new FakeCloudflareTurn();
    /** 무효화 재시도가 쉬려고 한 시간들. 실제로는 기다리지 않는다. */
    final List<Duration> pauses = new CopyOnWriteArrayList<>();
    Instant now = Instant.parse("2026-12-31T00:00:00Z");

    @AfterEach
    void stop() {
        cloudflare.close();
    }

    TurnCredentials credentials(String keyId, String token) {
        TurnSettings settings = new TurnSettings(keyId, token, TTL);
        return new TurnCredentials(settings, new CloudflareTurnClient(settings, cloudflare.baseUrl(),
                Duration.ofSeconds(1), Duration.ofMillis(500)), () -> now, pauses::add);
    }

    TurnCredentials credentials() {
        return credentials(FakeCloudflareTurn.KEY_ID, FakeCloudflareTurn.TOKEN);
    }

    @Test
    void 문서의_주소로_토큰과_TTL을_보내_발급받는다() {
        TurnCredentials.Grant grant = credentials().forLive(1L).orElseThrow();

        assertThat(cloudflare.generations()).singleElement().satisfies(request -> {
            assertThat(request.method()).isEqualTo("POST");
            assertThat(request.path()).isEqualTo("/v1/turn/keys/test-key-id/credentials/generate-ice-servers");
            assertThat(request.authorization()).isEqualTo("Bearer k1-test-token");
            // 방송 번호 같은 서비스 정보를 밖으로 보내지 않는다: ttl 하나뿐이다
            assertThat(request.body()).isEqualTo("{\"ttl\":21600}");
            assertThat(request.contentLength()).isEqualTo("13");
        });
        assertThat(grant.server().username()).isEqualTo("user-1");
        assertThat(grant.server().credential()).isEqualTo("pass-of-user-1");
    }

    @Test
    void STUN과_53번_포트를_빼고_TURN_주소만_남긴다() {
        assertThat(credentials().forLive(1L).orElseThrow().server().urls()).containsExactly(
                "turn:turn.cloudflare.com:3478?transport=udp", "turn:turn.cloudflare.com:3478?transport=tcp",
                "turns:turn.cloudflare.com:5349?transport=tcp", "turn:turn.cloudflare.com:443?transport=udp",
                "turn:turn.cloudflare.com:80?transport=tcp", "turns:turn.cloudflare.com:443?transport=tcp");
    }

    @Test
    void 같은_라이브는_동시에_물어도_한_번만_발급하고_다른_라이브는_따로_발급한다() throws Exception {
        TurnCredentials credentials = credentials();
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            Callable<String> ask = () -> credentials.forLive(1L).orElseThrow().server().username();
            for (var answer : pool.invokeAll(List.of(ask, ask, ask, ask, ask))) {
                assertThat(answer.get()).isEqualTo("user-1");
            }
        }
        assertThat(credentials.forLive(2L).orElseThrow().server().username()).isEqualTo("user-2");
        assertThat(cloudflare.generations()).hasSize(2);
    }

    @Test
    void 수명이_절반_남으면_새로_발급하고_갱신_시각은_언제_받아도_만료보다_앞선다() {
        TurnCredentials credentials = credentials();
        assertThat(credentials.forLive(1L).orElseThrow().refreshAfter()).isEqualTo(Duration.ofMinutes(162));

        now = now.plus(Duration.ofHours(3)).minusSeconds(1);
        TurnCredentials.Grant late = credentials.forLive(1L).orElseThrow();
        assertThat(late.server().username()).isEqualTo("user-1");
        assertThat(late.refreshAfter()).isEqualTo(Duration.ofMinutes(162));

        now = now.plusSeconds(1);
        assertThat(credentials.forLive(1L).orElseThrow().server().username()).isEqualTo("user-2");
    }

    @Test
    void 실패하면_비어_있고_잠시_동안은_다시_묻지_않는다(CapturedOutput output) {
        TurnCredentials credentials = credentials();
        cloudflare.failWith(500);
        assertThat(credentials.forLive(1L)).isEmpty();
        assertThat(credentials.forLive(2L)).isEmpty();
        assertThat(cloudflare.generations()).hasSize(1);
        assertThat(output).contains("TURN").doesNotContain(FakeCloudflareTurn.TOKEN);

        cloudflare.failWith(0);
        now = now.plusSeconds(30);
        assertThat(credentials.forLive(1L)).isPresent();
    }

    @Test
    void 교체에_실패하면_아직_살아_있는_것을_만료_전까지_쓴다() {
        TurnCredentials credentials = credentials();
        credentials.forLive(1L);
        cloudflare.failWith(500);

        now = now.plus(Duration.ofHours(5));
        TurnCredentials.Grant old = credentials.forLive(1L).orElseThrow();
        assertThat(old.server().username()).isEqualTo("user-1");
        assertThat(old.refreshAfter()).isEqualTo(Duration.ofMinutes(54));

        now = now.plus(Duration.ofHours(1));
        assertThat(credentials.forLive(1L)).isEmpty();
    }

    @Test
    void 응답이_느리면_제한_시간_뒤에_포기한다() {
        cloudflare.delay(Duration.ofSeconds(5));
        long started = System.nanoTime();

        assertThat(credentials().forLive(1L)).isEmpty();

        assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofSeconds(3));
    }

    @Test
    void 헤더에_넣을_수_없는_토큰이어도_예외나_로그로_새지_않는다(CapturedOutput output) {
        assertThat(credentials("id", "se\ncret").forLive(1L)).isEmpty();
        assertThat(output).doesNotContain("cret");
    }

    @Test
    void 끝난_라이브의_자격_증명은_교체_전_것까지_모두_무효로_만든다() {
        TurnCredentials credentials = credentials();
        credentials.forLive(1L);
        credentials.forLive(2L);
        now = now.plus(Duration.ofHours(4));
        credentials.forLive(1L);

        credentials.revoke(1L);

        await().atMost(Duration.ofSeconds(5)).untilAsserted(() ->
                assertThat(cloudflare.revoked()).containsExactlyInAnyOrder("user-1", "user-3"));
    }

    @Test
    void 무효화가_실패하면_쉬었다가_실패한_것만_다시_한다(CapturedOutput output) {
        TurnCredentials credentials = credentials();
        credentials.forLive(1L);
        now = now.plus(Duration.ofHours(4));
        credentials.forLive(1L);
        cloudflare.failRevocations(1);

        credentials.revoke(1L);

        await().atMost(Duration.ofSeconds(5)).untilAsserted(() ->
                assertThat(cloudflare.revoked()).containsExactly("user-1", "user-2", "user-1"));
        assertThat(pauses).containsExactly(Duration.ofSeconds(5));
        assertThat(output).doesNotContain("무효로 만들지 못했습니다");
    }

    @Test
    void 무효화가_끝내_실패하면_라이브_번호만_남기고_비밀_값은_남기지_않는다(CapturedOutput output) {
        TurnCredentials credentials = credentials();
        credentials.forLive(77L);
        cloudflare.failRevocations(100);

        credentials.revoke(77L);

        await().atMost(Duration.ofSeconds(5)).untilAsserted(() ->
                assertThat(output).contains("라이브 77 의 TURN 자격 증명 1개를 무효로 만들지 못했습니다"));
        assertThat(cloudflare.revoked()).hasSize(4);
        assertThat(pauses).containsExactly(Duration.ofSeconds(5), Duration.ofSeconds(30), Duration.ofMinutes(2));
        assertThat(output).doesNotContain(FakeCloudflareTurn.TOKEN, "pass-of-", "user-1");
    }

    @Test
    void 키나_토큰이_하나라도_없으면_꺼져_있고_밖으로_묻지_않는다() {
        assertThat(credentials("", "").forLive(1L)).isEmpty();
        assertThat(credentials("id", " ").forLive(1L)).isEmpty();
        assertThat(credentials("", "token").forLive(1L)).isEmpty();
        assertThat(cloudflare.generations()).isEmpty();
    }

    @Test
    void 문서의_한도_48시간을_넘는_TTL은_기동할_때_거절한다() {
        assertThatThrownBy(() -> new TurnSettings("id", "token", Duration.ofHours(49)))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("48");
    }
}
