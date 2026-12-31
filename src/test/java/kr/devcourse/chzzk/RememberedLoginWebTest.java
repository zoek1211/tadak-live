package kr.devcourse.chzzk;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import jakarta.servlet.http.Cookie;
import java.nio.file.Path;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import kr.devcourse.chzzk.member.MemberService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.context.WebApplicationContext;

/**
 * 로그인 유지(ADR 0006) 웹 테스트. "앱을 껐다 켠다"는 세션 쿠키 없이 로그인 유지 쿠키만 보내는 요청으로 흉내 낸다:
 * 만료일 없는 JSESSIONID 는 앱이 종료되면 사라지고, 만료일 있는 쿠키만 남는다.
 * 동시 요청·CSRF 쿠키·WebSocket 은 실제 포트가 필요해 {@link RememberedLoginHttpTest}에 있다.
 */
@SpringBootTest(properties = "chzzk.account.deletion-enabled=true")
// 토큰 저장 실패를 기록하는지 읽으려고 출력을 붙잡는다
@ExtendWith(OutputCaptureExtension.class)
class RememberedLoginWebTest {

    private static final String COOKIE = "remember-me";
    private static final String PASSWORD = "password1";
    private static final String BROWSER = "Mozilla/5.0 (Macintosh) Safari/605.1.15";
    private static final String IOS_APP = "Mozilla/5.0 (iPhone) Mobile/15E148 TadakLiveApp (ios)";

    @TempDir
    static Path dataDir;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("chzzk.data-dir", dataDir::toString);
    }

    @Autowired
    WebApplicationContext context;
    @Autowired
    MemberService members;
    /** 시간이 지난 것(만료)과 운영자가 DB 에서 하는 정지 해제는 화면으로 만들 수 없어 DB 를 직접 고친다. */
    @Autowired
    JdbcTemplate jdbc;

    MockMvc mvc;
    String loginId;

    @BeforeEach
    void signUpMember() throws Exception {
        mvc = TestWeb.mvc(context);
        loginId = TestLogin.newLoginId();
        signUp(loginId, BROWSER);
    }

    // ---------- 언제 유지하는가 ----------

    @Test
    void 웹에서_로그인_유지를_고르지_않으면_쿠키를_주지_않는다() throws Exception {
        assertThat(logIn(BROWSER, false).getCookie(COOKIE)).isNull();
    }

    @Test
    void 웹에서_로그인_유지를_고르면_세션이_없어도_30일_동안_로그인되어_있다() throws Exception {
        MockHttpServletResponse response = logIn(BROWSER, true);

        Cookie cookie = response.getCookie(COOKIE);
        assertThat(cookie.getMaxAge()).isEqualTo((int) Duration.ofDays(30).toSeconds());
        assertThat(cookie.isHttpOnly()).isTrue();
        assertThat(cookie.getAttribute("SameSite")).isEqualTo("Lax");
        assertThat(cookie.getPath()).isEqualTo("/");
        assertThat(isLoggedIn(cookie)).isTrue();
    }

    /**
     * 앱(desktop/src-tauri/src/user_agent.rs)이 웹뷰 User-Agent 끝에 표시를 붙인 모양 그대로다(#117).
     * 표시를 못 알아보면 오류 없이 로그인 유지만 조용히 꺼지므로 플랫폼마다 지킨다. visionos 는 아직 없는 플랫폼도 앱으로 보는지 본다.
     */
    @ParameterizedTest
    @ValueSource(strings = {
            "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) TadakLiveApp (macos)",
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0.0.0 Safari/537.36 "
                    + "Edg/140.0.0.0 TadakLiveApp (windows)",
            IOS_APP,
            "Mozilla/5.0 (Linux; Android 15; wv) AppleWebKit/537.36 Chrome/140.0.0.0 Mobile Safari/537.36 TadakLiveApp (android)",
            "Mozilla/5.0 TadakLiveApp (visionos)"})
    void 앱에서는_고르지_않아도_로그인이_유지된다(String userAgent) throws Exception {
        Cookie cookie = logIn(userAgent, false).getCookie(COOKIE);

        assertThat(cookie).isNotNull();
        assertThat(isLoggedIn(cookie)).isTrue();
        // 고를 것이 없으므로 로그인 화면에도 체크박스 대신 안내가 나온다
        assertThat(loginPage(userAgent)).doesNotContain("name=\"remember-me\"").contains("30일 동안 로그인이 유지돼요");
    }

    @Test
    void 앱에서_가입해도_로그인이_유지되고_웹에서_가입하면_유지하지_않는다() throws Exception {
        assertThat(isLoggedIn(signUp(TestLogin.newLoginId(), IOS_APP).getCookie(COOKIE))).isTrue();
        assertThat(signUp(TestLogin.newLoginId(), BROWSER).getCookie(COOKIE)).isNull();
    }

    @Test
    void 로그인_화면은_웹에만_꺼진_체크박스를_보인다() throws Exception {
        String web = loginPage(BROWSER);
        assertThat(web).contains("name=\"remember-me\"", "로그인 유지").doesNotContain("checked");
        assertThat(loginPage(IOS_APP)).doesNotContain("name=\"remember-me\"");
    }

    // ---------- 되살린 로그인은 보통 로그인과 같다 ----------

    @Test
    void 되살린_로그인은_세션을_만들어_다음_요청부터는_세션만으로_된다() throws Exception {
        Cookie cookie = logIn(IOS_APP, false).getCookie(COOKIE);

        MockHttpSession restored = (MockHttpSession) mvc.perform(get("/account").cookie(cookie))
                .andReturn().getRequest().getSession(false);

        assertThat(mvc.perform(get("/account").session(restored)).andReturn().getResponse().getStatus()).isEqualTo(200);
    }

    // ---------- 끝내기 ----------

    @Test
    void 로그아웃하면_쿠키가_지워지고_복사해_둔_쿠키로도_로그인되지_않는다() throws Exception {
        Cookie cookie = logIn(BROWSER, true).getCookie(COOKIE);

        MockHttpServletResponse response = perform(post("/logout").cookie(cookie));

        assertThat(response.getCookie(COOKIE).getMaxAge()).isZero();
        assertThat(isLoggedIn(cookie)).isFalse();
    }

    @Test
    void 한_기기에서_로그아웃해도_다른_기기의_로그인_유지는_남는다() throws Exception {
        Cookie phone = logIn(IOS_APP, false).getCookie(COOKIE);
        Cookie laptop = logIn(BROWSER, true).getCookie(COOKIE);

        perform(post("/logout").cookie(laptop));

        assertThat(isLoggedIn(phone)).isTrue();
    }

    @Test
    void 유지를_고르지_않고_다른_회원으로_로그인하면_앞_회원의_쿠키는_쓸_수_없다() throws Exception {
        Cookie before = logIn(BROWSER, true).getCookie(COOKIE);
        String other = TestLogin.newLoginId();
        signUp(other, BROWSER);

        MockHttpServletResponse response = perform(post("/login").cookie(before)
                .param("username", other).param("password", PASSWORD));

        // 남겨 두면 세션이 끝난 뒤 앞 회원으로 되살아난다
        assertThat(response.getCookie(COOKIE).getMaxAge()).isZero();
        assertThat(isLoggedIn(before)).isFalse();
    }

    @Test
    void 삼십일이_지난_쿠키로는_로그인되지_않고_다음_로그인_때_기록이_지워진다() throws Exception {
        Cookie cookie = logIn(BROWSER, true).getCookie(COOKIE);
        expireTokens();

        assertThat(isLoggedIn(cookie)).isFalse();

        logIn(BROWSER, true);
        assertThat(tokenCount()).isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"nonsense", "%zz", "JXp6"})
    void 모르는_쿠키는_지우고_비로그인으로_다룬다(String value) throws Exception {
        MockHttpServletResponse response = perform(get("/broadcasts").cookie(new Cookie(COOKIE, value)));

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getCookie(COOKIE).getMaxAge()).isZero();
    }

    @Test
    void 토큰_원문은_DB에_남지_않는다() throws Exception {
        Cookie cookie = logIn(BROWSER, true).getCookie(COOKIE);

        List<String> stored = jdbc.queryForList(
                "select token_hash from remembered_login where member_id = ?", String.class, memberId());

        assertThat(stored).hasSize(1).doesNotContain(cookie.getValue());
    }

    @Test
    void 유지_쿠키를_들고_로그인에_실패하면_서버의_토큰도_지워진다() throws Exception {
        Cookie cookie = logIn(BROWSER, true).getCookie(COOKIE);

        MockHttpServletResponse response = perform(post("/login").cookie(cookie)
                .param("username", loginId).param("password", "wrong-password"));

        assertThat(response.getRedirectedUrl()).isEqualTo("/login?error");
        assertThat(response.getCookie(COOKIE).getMaxAge()).isZero();
        assertThat(isLoggedIn(cookie)).isFalse();
    }

    // ---------- 새 로그인과 겹쳐 온 요청(#189) ----------

    @Test
    void 새로_로그인한_뒤_늦게_온_옛_쿠키는_로그인되지_않지만_새_쿠키를_지우지도_않는다() throws Exception {
        Cookie old = logIn(BROWSER, true).getCookie(COOKIE);
        perform(post("/login").cookie(old).param("username", loginId).param("password", PASSWORD).param(COOKIE, "on"));

        MockHttpServletResponse late = perform(get("/broadcasts").cookie(old));

        assertThat(late.getCookie(COOKIE)).as("쿠키를 지우는 Set-Cookie").isNull();
        assertThat(isLoggedIn(old)).isFalse();
    }

    @Test
    void 스스로_만료된_직후의_토큰도_새로_로그인하면_바뀐_것으로_본다() throws Exception {
        Cookie old = logIn(BROWSER, true).getCookie(COOKIE);
        expireTokens();
        perform(post("/login").cookie(old).param("username", loginId).param("password", PASSWORD).param(COOKIE, "on"));

        assertThat(perform(get("/broadcasts").cookie(old)).getCookie(COOKIE)).as("쿠키를 지우는 Set-Cookie").isNull();
        assertThat(isLoggedIn(old)).isFalse();
    }

    @Test
    void 새_로그인으로_바뀐_표시는_한_시간_뒤_다음_로그인_때_지워진다() throws Exception {
        Cookie old = logIn(BROWSER, true).getCookie(COOKIE);
        perform(post("/login").cookie(old).param("username", loginId).param("password", PASSWORD));
        assertThat(tokenCount()).isEqualTo(1);
        jdbc.update("update remembered_login set replaced_at = ? where member_id = ?",
                Timestamp.from(Instant.now().minusSeconds(3601)), memberId());

        logIn(BROWSER, true);

        // 남은 하나는 방금 만든 토큰이다
        assertThat(tokenCount()).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from remembered_login where member_id = ? and replaced_at is not null",
                Integer.class, memberId())).isZero();
    }

    // ---------- 되살린 세션은 토큰보다 오래가지 않는다 ----------

    @Test
    void 주인이_로그아웃하면_복사한_쿠키로_만들어_둔_세션도_끝난다() throws Exception {
        Cookie cookie = logIn(IOS_APP, false).getCookie(COOKIE);
        MockHttpSession copied = restoredSession(cookie);

        perform(post("/logout").cookie(cookie));

        assertThat(isLoggedIn(copied)).isFalse();
        // 비로그인으로 이어질 뿐이라 공개 화면은 그대로 열린다
        assertThat(perform(get("/broadcasts").session(copied)).getStatus()).isEqualTo(200);
    }

    @Test
    void 삼십일이_지나면_되살린_세션을_계속_쓰고_있었어도_끝난다() throws Exception {
        MockHttpSession restored = restoredSession(logIn(IOS_APP, false).getCookie(COOKIE));

        expireTokens();

        assertThat(isLoggedIn(restored)).isFalse();
    }

    @Test
    void 되살린_세션에서_비밀번호로_다시_로그인하면_그_세션은_남고_복사한_세션만_끝난다() throws Exception {
        Cookie cookie = logIn(BROWSER, true).getCookie(COOKIE);
        MockHttpSession mine = restoredSession(cookie);
        MockHttpSession copied = restoredSession(cookie);

        // 유지를 고르지 않아 앞의 토큰은 지워지고 새 토큰은 없다
        perform(post("/login").session(mine).cookie(cookie).param("username", loginId).param("password", PASSWORD));

        assertThat(isLoggedIn(mine)).isTrue();
        assertThat(isLoggedIn(copied)).isFalse();
    }

    @Test
    void 비밀번호로_로그인한_세션은_토큰이_만료돼도_끝나지_않는다() throws Exception {
        MockHttpSession session = (MockHttpSession) mvc.perform(post("/login").param("username", loginId)
                .param("password", PASSWORD).param("remember-me", "true")).andReturn().getRequest().getSession(false);

        expireTokens();

        assertThat(isLoggedIn(session)).isTrue();
    }

    // ---------- 토큰을 저장하지 못할 때 ----------

    @Test
    void 토큰을_저장하지_못해도_로그인과_가입은_되고_유지만_되지_않는다(CapturedOutput output) throws Exception {
        String newcomer = TestLogin.newLoginId();
        // 표를 잠시 치워 실제 DB 오류를 낸다
        jdbc.execute("alter table remembered_login rename to remembered_login_away");
        try {
            assertThat(logIn(IOS_APP, false).getCookie(COOKIE)).isNull();
            MockHttpServletResponse signedUp = signUp(newcomer, IOS_APP);
            assertThat(signedUp.getRedirectedUrl()).isEqualTo("/");
            assertThat(signedUp.getCookie(COOKIE)).isNull();
        } finally {
            jdbc.execute("alter table remembered_login_away rename to remembered_login");
        }
        assertThat(members.findByLoginId(newcomer)).isPresent();
        assertThat(output).contains("로그인 유지 토큰을 저장하지 못했습니다");
    }

    // ---------- 탈퇴, 정지, 탈퇴 비밀번호 5번 ----------

    @Test
    void 탈퇴하면_모든_기기의_쿠키로_로그인되지_않고_토큰이_지워진다() throws Exception {
        Cookie phone = logIn(IOS_APP, false).getCookie(COOKIE);
        Cookie laptop = logIn(BROWSER, true).getCookie(COOKIE);
        Long id = memberId();

        assertThat(perform(post("/account/delete").cookie(laptop).param("password", PASSWORD)).getRedirectedUrl())
                .isEqualTo("/broadcasts?deleted");

        assertThat(jdbc.queryForObject("select count(*) from remembered_login where member_id = ?", Integer.class, id))
                .isZero();
        assertThat(isLoggedIn(phone)).isFalse();
        assertThat(isLoggedIn(laptop)).isFalse();
    }

    @Test
    void 정지되면_쿠키로_로그인되지_않고_정지를_풀어도_옛_쿠키는_되살아나지_않는다() throws Exception {
        Cookie phone = logIn(IOS_APP, false).getCookie(COOKIE);

        members.suspend(memberId());

        assertThat(tokenCount()).isZero();
        assertThat(isLoggedIn(phone)).isFalse();
        jdbc.update("update member set suspended_at = null where id = ?", memberId());
        assertThat(isLoggedIn(phone)).isFalse();
    }

    @Test
    void 정지와_겹쳐_늦게_만들어진_토큰도_로그인시키지_않고_지운다() throws Exception {
        Cookie phone = logIn(IOS_APP, false).getCookie(COOKIE);
        // 로그인 검사 → 정지(토큰 삭제) → 토큰 저장 순서로 겹친 결과: 정지된 회원에게 토큰이 남아 있다
        jdbc.update("update member set suspended_at = ? where id = ?", Timestamp.from(Instant.now()), memberId());

        assertThat(isLoggedIn(phone)).isFalse();
        assertThat(tokenCount()).isZero();
    }

    @Test
    void 탈퇴_비밀번호를_다섯_번_틀리면_로그인_유지도_끝난다() throws Exception {
        Cookie cookie = logIn(BROWSER, true).getCookie(COOKIE);
        MockHttpSession session = restoredSession(cookie);

        for (int i = 0; i < 5; i++) {
            perform(post("/account/delete").session(session).cookie(cookie).param("password", "wrong-password"));
        }

        // 쿠키가 남으면 로그아웃시켜도 다음 요청에서 바로 다시 로그인된다
        assertThat(isLoggedIn(cookie)).isFalse();
    }

    // ---------- 도우미 ----------

    private MockHttpServletResponse perform(MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request).andReturn().getResponse();
    }

    private MockHttpServletResponse signUp(String id, String userAgent) throws Exception {
        return perform(post("/signup").header(HttpHeaders.USER_AGENT, userAgent)
                .param("loginId", id).param("password", PASSWORD).param("nickname", "테스터").param("agreeTerms", "true"));
    }

    private MockHttpServletResponse logIn(String userAgent, boolean remember) throws Exception {
        MockHttpServletRequestBuilder request = post("/login").header(HttpHeaders.USER_AGENT, userAgent)
                .param("username", loginId).param("password", PASSWORD);
        MockHttpServletResponse response = perform(remember ? request.param("remember-me", "true") : request);
        assertThat(response.getRedirectedUrl()).isEqualTo("/");
        return response;
    }

    private String loginPage(String userAgent) throws Exception {
        return perform(get("/login").header(HttpHeaders.USER_AGENT, userAgent)).getContentAsString();
    }

    /** 세션 없이 이 쿠키만으로 로그인 전용 화면이 열리는가. */
    private boolean isLoggedIn(Cookie cookie) throws Exception {
        assertThat(cookie).as("로그인 유지 쿠키").isNotNull();
        return perform(get("/account").cookie(cookie)).getStatus() == 200;
    }

    private boolean isLoggedIn(MockHttpSession session) throws Exception {
        return perform(get("/account").session(session)).getStatus() == 200;
    }

    /** 이 쿠키로 되살린 새 세션. 같은 쿠키로 여러 번 부르면 서로 다른 브라우저(쿠키를 복사한 쪽)처럼 세션이 따로 생긴다. */
    private MockHttpSession restoredSession(Cookie cookie) throws Exception {
        MockHttpSession session = (MockHttpSession) mvc.perform(get("/account").cookie(cookie))
                .andReturn().getRequest().getSession(false);
        assertThat(isLoggedIn(session)).isTrue();
        return session;
    }

    /** 이 회원의 토큰이 만들어진 지 30일이 지난 것처럼 만든다. */
    private void expireTokens() {
        jdbc.update("update remembered_login set expires_at = ? where member_id = ?",
                Timestamp.from(Instant.now().minusSeconds(1)), memberId());
    }

    private Long memberId() {
        return members.findByLoginId(loginId).orElseThrow().getId();
    }

    private int tokenCount() {
        return jdbc.queryForObject("select count(*) from remembered_login where member_id = ?", Integer.class, memberId());
    }
}
