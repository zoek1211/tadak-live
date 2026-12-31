package kr.devcourse.chzzk;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.http.Cookie;
import java.nio.file.Path;
import kr.devcourse.chzzk.member.MemberService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.context.WebApplicationContext;

/** 앱 첫 화면 머리글이 쓰는 로그인 여부 API(#170): 참·거짓만 돌려주고, 캐시되지 않고, CORS 규칙을 넓히지 않는다. */
@SpringBootTest(properties = "chzzk.account.deletion-enabled=true")
class LoginStatusApiTest {

    @TempDir
    static Path dataDir;

    @DynamicPropertySource
    static void dataDir(DynamicPropertyRegistry registry) {
        registry.add("chzzk.data-dir", dataDir::toString);
    }

    @Autowired
    WebApplicationContext context;

    @Autowired
    MemberService members;

    MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = TestWeb.mvc(context);
    }

    @Test
    void 비로그인이면_거짓을_주고_세션을_만들지_않는다() throws Exception {
        mvc.perform(get("/api/login-status"))
                .andExpect(status().isOk())
                .andExpect(content().json("{\"loggedIn\":false}", JsonCompareMode.STRICT))
                // 앱이 앞으로 올 때마다 묻는 주소라, 물을 때마다 빈 세션이 쌓이면 안 된다
                .andExpect(result -> assertThat(result.getRequest().getSession(false)).isNull());
    }

    @Test
    void 로그인했으면_참만_주고_회원_정보는_싣지_않는다() throws Exception {
        MockHttpSession session = MemberSessions.signUpAs(mvc, "불씨");

        // STRICT: 닉네임·번호 같은 다른 필드가 더해지면 실패한다
        mvc.perform(get("/api/login-status").session(session))
                .andExpect(status().isOk())
                .andExpect(content().json("{\"loggedIn\":true}", JsonCompareMode.STRICT));
    }

    @Test
    void 로그아웃한_세션이면_거짓이다() throws Exception {
        MockHttpSession session = MemberSessions.signUpAs(mvc, "잔불");
        mvc.perform(post("/logout").session(session));

        // 로그아웃 뒤에도 앱에는 옛 JSESSIONID 쿠키가 남는다. 서버에는 그 세션이 없으므로 새 요청과 같다
        mvc.perform(get("/api/login-status"))
                .andExpect(content().json("{\"loggedIn\":false}", JsonCompareMode.STRICT));
        assertThat(session.isInvalid()).isTrue();
    }

    @Test
    void 이용_정지된_회원의_남은_세션은_401이고_화면_요청이_정리한_뒤에는_거짓이다() throws Exception {
        MockHttpSession app = signUp("suspended170");

        members.suspend(members.findByLoginId("suspended170").orElseThrow().getId());

        assert401UntilPageRequest(app);
    }

    @Test
    void 탈퇴한_회원의_남은_세션도_401이고_화면_요청이_정리한_뒤에는_거짓이다() throws Exception {
        MockHttpSession web = signUp("deleted170");
        MockHttpSession app = (MockHttpSession) mvc.perform(post("/login")
                        .param("username", "deleted170").param("password", "password1"))
                .andReturn().getRequest().getSession(false);

        mvc.perform(post("/account/delete").session(web).param("password", "password1"))
                .andExpect(status().is3xxRedirection());

        assert401UntilPageRequest(app);
    }

    @Test
    void 로그인_유지_쿠키만_있어도_참이고_쓰지_못할_세션을_만들지_않는다() throws Exception {
        Cookie remembered = rememberedCookie("remembered170");

        // 앱을 껐다 켠 직후: 세션 쿠키는 사라지고 로그인 유지 쿠키만 남는다. 앱은 응답의 새 세션 쿠키를 버리므로
        // 물을 때마다 세션이 만들어지면 아무도 쓰지 못하는 세션이 만료될 때까지 쌓인다
        mvc.perform(get("/api/login-status").cookie(remembered).accept(MediaType.APPLICATION_JSON))
                .andExpect(content().json("{\"loggedIn\":true}", JsonCompareMode.STRICT))
                .andExpect(result -> assertThat(result.getRequest().getSession(false)).isNull());
    }

    @Test
    void 로그인_유지로_물어도_원래_있던_세션은_그대로다() throws Exception {
        Cookie remembered = rememberedCookie("remembered171");
        MockHttpSession anonymous = new MockHttpSession();
        String id = anonymous.getId();

        // 세션 번호가 바뀌면 앱은 새 번호를 받지 못해 웹뷰가 들고 있던 세션을 잃는다
        mvc.perform(get("/api/login-status").session(anonymous).cookie(remembered))
                .andExpect(content().json("{\"loggedIn\":true}", JsonCompareMode.STRICT));

        assertThat(anonymous.getId()).isEqualTo(id);
        assertThat(anonymous.getAttributeNames().hasMoreElements()).isFalse();
    }

    @Test
    void 로그아웃해_토큰이_지워진_로그인_유지_쿠키는_거짓이다() throws Exception {
        Cookie remembered = rememberedCookie("remembered172");
        mvc.perform(post("/logout").cookie(remembered));

        mvc.perform(get("/api/login-status").cookie(remembered))
                .andExpect(content().json("{\"loggedIn\":false}", JsonCompareMode.STRICT));
    }

    /** 가입한 뒤 앱에서 로그인해 받은 로그인 유지 쿠키. */
    private Cookie rememberedCookie(String loginId) throws Exception {
        signUp(loginId);
        return mvc.perform(post("/login").header("User-Agent", "Mozilla/5.0 TadakLiveApp (macos)")
                        .param("username", loginId).param("password", "password1"))
                .andReturn().getResponse().getCookie("remember-me");
    }

    /** 정해 둔 아이디로 가입하고 로그인된 세션을 돌려준다(MemberSessions 는 아이디를 알려 주지 않는다). */
    private MockHttpSession signUp(String loginId) throws Exception {
        return (MockHttpSession) mvc.perform(post("/signup")
                        .param("loginId", loginId).param("password", "password1").param("nickname", loginId)
                        .param("agreeTerms", "true"))
                .andReturn().getRequest().getSession(false);
    }

    /**
     * 앱은 응답의 쿠키를 버린다. 여기서 세션을 끝내면 CSRF 쿠키가 바뀐 것을 웹뷰가 모르므로(#187) 몇 번을 물어도 401 로 답만 하고,
     * 쿠키를 받는 다음 화면 요청이 세션을 끝내며 토큰을 바꾼다.
     */
    private void assert401UntilPageRequest(MockHttpSession app) throws Exception {
        for (int i = 0; i < 2; i++) {
            mvc.perform(get("/api/login-status").session(app).accept(MediaType.APPLICATION_JSON))
                    .andExpect(status().isUnauthorized())
                    .andExpect(cookie().doesNotExist("XSRF-TOKEN"));
        }
        assertThat(app.isInvalid()).isFalse();

        // 세션은 남아 있어도 쓸 수 없다: 다른 요청은 모두 그 자리에서 끊긴다
        mvc.perform(get("/account").session(app))
                .andExpect(redirectedUrl("/login"))
                .andExpect(cookie().maxAge("XSRF-TOKEN", 0));
        assertThat(app.isInvalid()).isTrue();
        // 앱은 옛 쿠키를 계속 보내지만 서버에는 그 세션이 없다
        mvc.perform(get("/api/login-status").accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(content().json("{\"loggedIn\":false}", JsonCompareMode.STRICT));
    }

    @Test
    void 응답은_어디에도_저장되지_않는다() throws Exception {
        mvc.perform(get("/api/login-status"))
                .andExpect(header().string("Cache-Control", containsString("no-store")));
    }

    @Test
    void 다른_출처에는_자격_증명을_허용하지_않는다() throws Exception {
        // 웹 페이지가 남의 로그인 여부를 읽을 수 없게: /api/** 의 쿠키 없는 CORS 규칙 그대로다
        mvc.perform(get("/api/login-status").header("Origin", "https://evil.example"))
                .andExpect(header().string("Access-Control-Allow-Origin", "*"))
                .andExpect(header().doesNotExist("Access-Control-Allow-Credentials"));
    }
}
