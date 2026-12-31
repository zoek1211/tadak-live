package kr.devcourse.chzzk;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.jayway.jsonpath.JsonPath;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.Executors;
import kr.devcourse.chzzk.live.FakeCloudflareTurn;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** 브라우저가 받는 ICE 서버 목록: 화면에는 STUN 만, TURN 자격 증명은 방송 중인 라이브의 GET /live/{id}/ice-servers 로만 나간다. */
class IceServersTest {

    static final String STUN = "stun:stun.l.google.com:19302";

    static String iceServersPath(String liveId) {
        return "/live/" + liveId + "/ice-servers";
    }

    /** 키를 등록하기 전 배포: 지금처럼 STUN 만 쓴다. */
    @Nested
    @SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
    class TURN_설정이_없을_때 {

        @TempDir
        static Path dataDir;

        @DynamicPropertySource
        static void props(DynamicPropertyRegistry registry) {
            registry.add("chzzk.data-dir", dataDir::toString);
        }

        @LocalServerPort
        int port;

        @Test
        void 화면은_STUN만_내려받고_중계를_묻지_않는다() throws Exception {
            TestLogin.Http owner = TestLogin.member(port);
            String broadcast = owner.get("/live/new").body();
            String watch = owner.get("/live/" + owner.startedLiveId("ICE 확인")).body();

            for (String html : new String[] {broadcast, watch}) {
                assertThat(html).contains(STUN, "var relayEnabled = false").doesNotContain("turn:");
            }
        }

        @Test
        void 목록_주소도_STUN만_주고_갱신_시각이_없다() throws Exception {
            TestLogin.Http owner = TestLogin.member(port);
            String body = owner.get(iceServersPath(owner.startedLiveId("ICE 확인"))).body();

            assertThat(JsonPath.<List<String>>read(body, "$.iceServers[*].urls")).containsExactly(STUN);
            assertThat(JsonPath.<Object>read(body, "$.refreshAfterSeconds")).isNull();
        }
    }

    /** Cloudflare TURN 키를 넣은 배포(가짜 서버). */
    @Nested
    @SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
    class TURN_설정이_있을_때 {

        @TempDir
        static Path dataDir;

        static final FakeCloudflareTurn CLOUDFLARE = new FakeCloudflareTurn();

        @DynamicPropertySource
        static void props(DynamicPropertyRegistry registry) {
            registry.add("chzzk.data-dir", dataDir::toString);
            registry.add("chzzk.turn.key-id", () -> FakeCloudflareTurn.KEY_ID);
            registry.add("chzzk.turn.api-token", () -> FakeCloudflareTurn.TOKEN);
            registry.add("chzzk.turn.base-url", CLOUDFLARE::baseUrl);
        }

        @AfterAll
        static void stop() {
            CLOUDFLARE.close();
        }

        @LocalServerPort
        int port;

        @Test
        void 화면에는_자격_증명도_토큰도_없고_화면을_열어도_발급하지_않는다() throws Exception {
            TestLogin.Http owner = TestLogin.member(port);
            int before = CLOUDFLARE.generations().size();
            String broadcast = owner.get("/live/new").body();
            String watch = owner.get("/live/" + owner.startedLiveId("ICE 확인")).body();

            for (String html : new String[] {broadcast, watch}) {
                assertThat(html).contains(STUN, "var relayEnabled = true")
                        .doesNotContain("turn:", "pass-of-", FakeCloudflareTurn.TOKEN, FakeCloudflareTurn.KEY_ID);
            }
            assertThat(CLOUDFLARE.generations()).hasSize(before);
        }

        @Test
        void 방송_중이면_비로그인_시청자도_STUN_다음에_TURN을_받고_저장되지_않는다() throws Exception {
            String id = TestLogin.member(port).startedLiveId("ICE 확인");
            HttpResponse<String> response = TestLogin.Http.anonymous(port).get(iceServersPath(id));

            assertThat(response.statusCode()).isEqualTo(200);
            assertThat(response.headers().firstValue("Cache-Control").orElse("")).contains("no-store");
            assertThat(JsonPath.<String>read(response.body(), "$.iceServers[0].urls")).isEqualTo(STUN);
            assertThat(JsonPath.<String>read(response.body(), "$.iceServers[1].username")).startsWith("user-");
            assertThat(JsonPath.<String>read(response.body(), "$.iceServers[1].credential")).startsWith("pass-of-user-");
            assertThat(JsonPath.<Integer>read(response.body(), "$.refreshAfterSeconds")).isPositive();
            assertThat(response.body()).doesNotContain(FakeCloudflareTurn.TOKEN, FakeCloudflareTurn.KEY_ID);
        }

        @Test
        void 끝난_라이브는_409_없는_라이브는_404이고_발급하지_않는다() throws Exception {
            TestLogin.Http owner = TestLogin.member(port);
            String id = owner.startedLiveId("ICE 확인");
            owner.post("/live/" + id + "/end");
            int before = CLOUDFLARE.generations().size();

            assertThat(TestLogin.Http.anonymous(port).get(iceServersPath(id)).statusCode()).isEqualTo(409);
            assertThat(TestLogin.Http.anonymous(port).get(iceServersPath("999999")).statusCode()).isEqualTo(404);
            assertThat(CLOUDFLARE.generations()).hasSize(before);
        }

        /** 같은 확인이 두 번 있는 이유: 첫 확인 뒤 발급을 기다리는 사이 끝난 방송에는 자격 증명을 내주지 않는다. */
        @Test
        void 발급하는_사이_방송이_끝나면_409이고_그_자격_증명을_무효로_만든다() throws Exception {
            TestLogin.Http owner = TestLogin.member(port);
            String id = owner.startedLiveId("ICE 확인");
            int before = CLOUDFLARE.generations().size();
            // 읽기 제한 시간(2초)보다 짧아야 발급 자체는 성공한다
            CLOUDFLARE.delay(Duration.ofSeconds(1));
            try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
                var answer = pool.submit(() -> TestLogin.Http.anonymous(port).get(iceServersPath(id)));
                await().atMost(Duration.ofSeconds(5)).until(() -> CLOUDFLARE.generations().size() > before);

                assertThat(owner.post("/live/" + id + "/end").statusCode()).isEqualTo(200);

                assertThat(answer.get().statusCode()).isEqualTo(409);
                String username = "user-" + CLOUDFLARE.generations().size();
                await().atMost(Duration.ofSeconds(5)).until(() -> CLOUDFLARE.revoked().contains(username));
            } finally {
                CLOUDFLARE.delay(Duration.ZERO);
            }
        }

        @Test
        void 방송이_끝나면_그_라이브의_자격_증명을_무효로_만든다() throws Exception {
            TestLogin.Http owner = TestLogin.member(port);
            String id = owner.startedLiveId("ICE 확인");
            String username = JsonPath.read(owner.get(iceServersPath(id)).body(), "$.iceServers[1].username");

            owner.post("/live/" + id + "/end");

            await().atMost(Duration.ofSeconds(5)).until(() -> CLOUDFLARE.revoked().contains(username));
        }
    }
}
