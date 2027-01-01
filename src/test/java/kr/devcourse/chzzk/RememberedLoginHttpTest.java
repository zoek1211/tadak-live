package kr.devcourse.chzzk;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * 로그인 유지(ADR 0006)를 실제 포트로 확인한다: 앱을 켠 직후의 동시 요청, 응답 쿠키를 잃은 요청, CSRF 쿠키, WebSocket.
 * MockMvc 를 섞어 쓰지 않는다: MockMvc 의 csrf() 는 같은 컨텍스트의 CSRF 저장소를 테스트용으로 바꿔치기해,
 * 그 뒤의 실제 요청이 쿠키 방식 CSRF 를 쓰지 않게 된다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class RememberedLoginHttpTest {

    private static final String COOKIE = "remember-me";

    @TempDir
    static Path dataDir;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("chzzk.data-dir", dataDir::toString);
    }

    @LocalServerPort
    int port;

    @Test
    void 로그인_유지_쿠키만으로_방송을_시작하고_방송자로_접속한다() throws Exception {
        TestLogin.Http restarted = restartedApp();

        String liveId = restarted.startedLiveId("다시 켠 앱의 방송");

        // 핸드셰이크 검사(SignalingConfig)는 HTTP 세션의 로그인 정보를 읽는다: 같은 요청에서 되살린 로그인도 보여야 한다
        try (SignalingClient ignored = SignalingClient.broadcaster(port, liveId, restarted)) {
            assertThat(restarted.isEnded(liveId)).isFalse();
        }
    }

    @Test
    void 되살릴_때_CSRF_토큰을_바꾸지_않아_열어_둔_화면의_다음_요청도_된다() throws Exception {
        HttpResponse<String> response = restartedApp().get("/account");

        // 토큰을 바꾸면(XSRF-TOKEN 을 지우거나 새로 주면) 이미 열린 화면이 들고 있는 옛 토큰의 요청이 403 이 된다
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().allValues("Set-Cookie")).noneMatch(c -> c.startsWith("XSRF-TOKEN="));
    }

    // ---------- 동시 요청, 응답을 잃은 요청 ----------

    @Test
    void 앱을_켠_직후_같은_쿠키의_동시_요청이_모두_로그인되고_그_뒤에도_유지된다() throws Exception {
        TestLogin.Http restarted = restartedApp();
        int requests = 16;
        CyclicBarrier together = new CyclicBarrier(requests);

        List<Future<Integer>> results = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(requests)) {
            Callable<Integer> request = () -> {
                together.await();
                return restarted.get("/account").statusCode();
            };
            for (int i = 0; i < requests; i++) {
                results.add(pool.submit(request));
            }
        }

        for (Future<Integer> result : results) {
            assertThat(result.get()).isEqualTo(200);
        }
        assertThat(restarted.get("/account").statusCode()).isEqualTo(200);
    }

    @Test
    void 상태만_묻고_Set_Cookie를_버려도_원래_쿠키로_계속_로그인된다() throws Exception {
        TestLogin.Http restarted = restartedApp();

        // 응답 쿠키를 저장하지 않는 클라이언트(#170 의 Rust 상태 확인)가 먼저 여러 번 묻는다
        for (int i = 0; i < 3; i++) {
            HttpResponse<String> response = restarted.get("/account");
            assertThat(response.statusCode()).isEqualTo(200);
            assertThat(response.headers().allValues("Set-Cookie")).noneMatch(c -> c.startsWith(COOKIE + "="));
        }
        assertThat(restarted.get("/account").statusCode()).isEqualTo(200);
    }

    @Test
    void 토큰이_지워지면_되살린_세션으로는_방송자로_접속할_수_없다() throws Exception {
        TestLogin.Http owner = restartedApp();
        String liveId = owner.startedLiveId("로그아웃 뒤의 접속");
        // 복사한 쿠키로 한 번 요청해 세션을 얻고, 그 뒤로는 세션 쿠키만 쓰는 사람
        String sessionCookie = owner.get("/account").headers().allValues("Set-Cookie").stream()
                .filter(c -> c.startsWith("JSESSIONID=")).findFirst().orElseThrow();
        TestLogin.Http copied = new TestLogin.Http(port, sessionCookie.substring(0, sessionCookie.indexOf(';')));
        SignalingClient.broadcaster(port, liveId, copied).close();

        owner.post("/logout");

        assertThat(SignalingClient.rejectedStatus(() -> SignalingClient.broadcaster(port, liveId, copied))).isEqualTo(401);
    }

    // ---------- 되살린 로그인이 끝나면 CSRF 토큰도 바뀐다(#187) ----------

    @Test
    void 되살린_로그인이_끝나면_토큰이_바뀌고_그_응답의_화면은_새_토큰을_쓴다() throws Exception {
        TestLogin.Http ended = endedRestoredSession();

        HttpResponse<String> page = ended.get("/broadcasts");

        // 뒤로 가기로 되살아난 옛 화면은 이 쿠키가 바뀐 것으로 로그인이 끝난 것을 안다
        String token = lastCsrfCookie(page);
        assertThat(token).isNotEmpty().isNotEqualTo(TestLogin.CSRF);
        // 쿠키만 바꾸고 화면에 옛 토큰을 넣으면 그 화면의 첫 제출이 403 이 된다
        assertThat(page.body()).contains("name=\"_csrf\" content=\"" + token + "\"");
    }

    @Test
    void 되살린_로그인이_끝난_줄_모르고_열어_둔_화면에서_보낸_요청은_403이_아니라_로그인_화면으로_간다() throws Exception {
        HttpResponse<String> response = endedRestoredSession().post("/account/delete");

        assertThat(response.statusCode()).isEqualTo(302);
        assertThat(response.headers().firstValue("Location").orElseThrow()).endsWith("/login");
        assertThat(lastCsrfCookie(response)).isNotEqualTo(TestLogin.CSRF);
    }

    @Test
    void 로그인_여부만_물으면_거짓이라고_답하고_토큰을_바꾸는_일은_다음_화면에_맡긴다() throws Exception {
        TestLogin.Http ended = endedRestoredSession();

        // 앱은 이 응답의 쿠키를 버린다. 여기서 세션을 정리하면 웹뷰의 토큰은 영영 바뀌지 않는다
        HttpResponse<String> status = ended.get("/api/login-status");
        assertThat(status.body()).isEqualTo("{\"loggedIn\":false}");
        assertThat(status.headers().allValues("Set-Cookie")).noneMatch(c -> c.startsWith("XSRF-TOKEN="));

        assertThat(lastCsrfCookie(ended.get("/broadcasts"))).isNotEqualTo(TestLogin.CSRF);
    }

    /** 끝난 로그인으로 되돌릴 수 없는 일을 하지 못한다. 앱이 부르는 삭제(#202)도 토큰을 바꾸는 일은 다음 화면에 맡긴다. */
    @Test
    void 되살린_로그인이_끝난_세션으로는_내_다시_보기를_지울_수_없다() throws Exception {
        TestLogin.Http owner = restartedApp();
        String page = URI.create(owner.send(owner.request("/broadcasts")
                        .header("Content-Type", "application/x-www-form-urlencoded")
                        .POST(HttpRequest.BodyPublishers.ofString("title=mine&videoUrl=https://cdn.example.com/vod/x.mp4")))
                .headers().firstValue("Location").orElseThrow()).getPath();
        TestLogin.Http ended = endedRestoredSession(owner);

        HttpResponse<String> response = ended.send(ended.request("/api" + page).DELETE());

        assertThat(response.statusCode()).isEqualTo(401);
        assertThat(response.headers().allValues("Set-Cookie")).noneMatch(c -> c.startsWith("XSRF-TOKEN="));
        assertThat(ended.get(page).statusCode()).isEqualTo(200);
    }

    /** 되살린 세션을 가졌지만 그 토큰은 이미 지워진 브라우저. 주인이 로그아웃한 뒤의 복사한 세션과 같다. */
    private TestLogin.Http endedRestoredSession() throws Exception {
        return endedRestoredSession(restartedApp());
    }

    /** owner 의 세션을 복사한 뒤 owner 가 로그아웃한다. 돌려주는 것은 복사한 세션만 가진 브라우저다. */
    private static TestLogin.Http endedRestoredSession(TestLogin.Http owner) throws Exception {
        String sessionCookie = owner.get("/account").headers().allValues("Set-Cookie").stream()
                .filter(c -> c.startsWith("JSESSIONID=")).findFirst().orElseThrow();
        owner.post("/logout");
        return new TestLogin.Http(owner.port(), sessionCookie.substring(0, sessionCookie.indexOf(';')));
    }

    /** 브라우저에 남는 CSRF 쿠키 값. 지우는 쿠키와 새 쿠키가 함께 오면 뒤의 것이 남는다. 지워지기만 했으면 빈 글자. */
    private static String lastCsrfCookie(HttpResponse<String> response) {
        return response.headers().allValues("Set-Cookie").stream().filter(c -> c.startsWith("XSRF-TOKEN="))
                .reduce((first, last) -> last).map(c -> c.substring("XSRF-TOKEN=".length(), c.indexOf(';'))).orElseThrow();
    }

    /**
     * 앱에서 가입(바로 로그인)한 뒤 앱을 껐다 켠 회원: 세션 쿠키 없이 로그인 유지 쿠키만 보낸다.
     * 이 클라이언트는 응답 쿠키를 저장하지 않으므로 요청마다 다시 로그인이 되살아난다.
     */
    private TestLogin.Http restartedApp() throws Exception {
        TestLogin.Http anonymous = TestLogin.Http.anonymous(port);
        HttpResponse<String> response = anonymous.send(anonymous.request("/signup")
                .header("User-Agent", "Mozilla/5.0 TadakLiveApp (ios)")
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(
                        "loginId=" + TestLogin.newLoginId() + "&password=password1&nickname=tester&agreeTerms=true")));
        String setCookie = response.headers().allValues("Set-Cookie").stream()
                .filter(c -> c.startsWith(COOKIE + "=")).findFirst().orElseThrow();
        return new TestLogin.Http(port, setCookie.substring(0, setCookie.indexOf(';')));
    }
}
