package kr.devcourse.chzzk;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.http.Cookie;
import java.nio.file.Path;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.context.WebApplicationContext;

/**
 * 로그아웃 뒤 뒤로 가기로 되살아난 회원 화면을 가리는 조각(#187, fragments/layout.html 의 member-page-guard).
 * 여기서는 서버의 몫만 본다: 회원에게 그린 화면마다 조각이 붙는지, 조각이 견주는 CSRF 토큰이 로그인·로그아웃 때 바뀌는지.
 * 조각의 동작은 desktop/test/member-page-guard.test.ts 가 본다.
 */
@SpringBootTest(properties = "chzzk.account.deletion-enabled=true")
class MemberPageGuardWebTest {

    private static final String GUARD = "id=\"member-page-guard\"";
    /** POST 결과 화면에만 붙는, 다시 보내지 않고 갈 곳. */
    private static final String LEAVE_TO = "data-leave-to=\"/broadcasts\"";

    @TempDir
    static Path dataDir;

    @DynamicPropertySource
    static void dataDir(DynamicPropertyRegistry registry) {
        registry.add("chzzk.data-dir", dataDir::toString);
    }

    @Autowired
    WebApplicationContext context;

    MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = TestWeb.mvc(context);
    }

    private MockHttpSession signUp(String loginId) throws Exception {
        return (MockHttpSession) mvc.perform(post("/signup").param("loginId", loginId).param("password", "password1")
                        .param("nickname", "닉" + loginId).param("agreeTerms", "true"))
                .andExpect(status().is3xxRedirection()).andReturn().getRequest().getSession(false);
    }

    private String html(String path, MockHttpSession session) throws Exception {
        var request = get(path);
        return mvc.perform(session == null ? request : request.session(session))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    @ParameterizedTest
    @ValueSource(strings = {"/account", "/account/lives", "/account/delete", "/broadcasts/new", "/live/new", "/broadcasts"})
    void 회원에게_그린_화면에는_공개_화면이라도_조각이_붙는다(String path) throws Exception {
        MockHttpSession me = signUp("guard" + Math.abs(path.hashCode() % 100000));

        assertThat(html(path, me)).contains(GUARD).doesNotContain(LEAVE_TO);
    }

    @Test
    void 비로그인_화면에는_조각이_없다() throws Exception {
        assertThat(html("/broadcasts", null)).doesNotContain(GUARD);
        assertThat(html("/login", null)).doesNotContain(GUARD);
    }

    @Test
    void POST_의_결과_화면은_다시_보내지_않고_목록으로_가게_한다() throws Exception {
        MockHttpSession me = signUp("guardpost");

        String wrongPassword = mvc.perform(post("/account/delete").session(me).param("password", "wrong"))
                .andExpect(status().isBadRequest()).andReturn().getResponse().getContentAsString();

        assertThat(wrongPassword).contains(GUARD, LEAVE_TO);
    }

    @Test
    void ExceptionHandler_가_그린_화면에도_조각이_붙는다() throws Exception {
        MockHttpSession me = signUp("guarderror");

        // 영상 없이 등록해 거절된 화면(#190: 전에는 비로그인 화면으로 그려져 조각이 빠졌다)
        String rejected = mvc.perform(post("/broadcasts").session(me).param("title", "영상 없는 방송"))
                .andExpect(status().isBadRequest()).andReturn().getResponse().getContentAsString();

        assertThat(rejected).contains(GUARD, LEAVE_TO);
    }

    @Test
    void 가입하면_바로_로그인되므로_CSRF_쿠키도_바뀐다() throws Exception {
        // 앞 회원의 세션이 만료된 브라우저에서 다른 사람이 가입해도 앞 회원의 화면이 되살아나면 안 된다.
        // 가입은 로그인 필터를 지나지 않아 AuthController 가 직접 바꾼다
        Cookie token = new Cookie("XSRF-TOKEN", "token-before");

        mvc.perform(post("/signup").cookie(token).param("_csrf", token.getValue())
                        .param("loginId", "guardjoin").param("password", "password1").param("nickname", "새손님")
                        .param("agreeTerms", "true"))
                .andExpect(status().is3xxRedirection()).andExpect(cookie().maxAge("XSRF-TOKEN", 0));
    }

    @Test
    void 로그인과_로그아웃은_CSRF_쿠키를_바꾼다() throws Exception {
        MockHttpSession me = signUp("guardcsrf");
        // TestWeb 이 요청마다 실어 주는 토큰 대신, 브라우저처럼 쿠키와 폼 필드로 보낸다
        Cookie token = new Cookie("XSRF-TOKEN", "token-before");

        mvc.perform(post("/logout").session(me).cookie(token).param("_csrf", token.getValue()))
                .andExpect(status().is3xxRedirection()).andExpect(cookie().maxAge("XSRF-TOKEN", 0));
        mvc.perform(post("/login").cookie(token).param("_csrf", token.getValue())
                        .param("username", "guardcsrf").param("password", "password1"))
                .andExpect(status().is3xxRedirection()).andExpect(cookie().maxAge("XSRF-TOKEN", 0));
    }
}
