package kr.devcourse.chzzk;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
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
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.context.WebApplicationContext;

/** 앱 플레이어가 내 다시 보기를 바로 지우는 API(#202): 소유자만 지우고, 앱이 버릴 쿠키나 세션을 만들지 않는다. */
@SpringBootTest
class RecordedBroadcastApiTest {

    private static final String MINE = "{\"ownedByMe\":true}";
    private static final String NOT_MINE = "{\"ownedByMe\":false}";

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
    void 올린_회원에게만_내_영상이라고_답하고_다른_정보는_싣지_않는다() throws Exception {
        MockHttpSession owner = MemberSessions.signUpAs(mvc, "주인");
        String api = register(owner);

        // STRICT: 회원 번호 같은 다른 필드가 더해지면 실패한다
        mvc.perform(get(api + "/ownership").session(owner))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", containsString("no-store")))
                .andExpect(content().json(MINE, JsonCompareMode.STRICT));
        // 닉네임이 같아도 다른 회원이다
        mvc.perform(get(api + "/ownership").session(MemberSessions.signUpAs(mvc, "주인")))
                .andExpect(content().json(NOT_MINE, JsonCompareMode.STRICT));
        mvc.perform(get(api + "/ownership"))
                .andExpect(content().json(NOT_MINE, JsonCompareMode.STRICT))
                .andExpect(result -> assertThat(result.getRequest().getSession(false)).isNull());
    }

    @Test
    void 소유자가_지우면_사라지고_다시_지우면_404다() throws Exception {
        MockHttpSession owner = MemberSessions.signUpAs(mvc, "주인");
        String api = register(owner);

        mvc.perform(delete(api).session(owner)).andExpect(status().isNoContent());

        mvc.perform(get(api.substring("/api".length()))).andExpect(status().isNotFound());
        mvc.perform(delete(api).session(owner)).andExpect(status().isNotFound());
        mvc.perform(get(api + "/ownership").session(owner)).andExpect(status().isNotFound());
    }

    @Test
    void 남이나_비로그인의_삭제는_거절하고_영상은_남는다() throws Exception {
        MockHttpSession owner = MemberSessions.signUpAs(mvc, "주인");
        String api = register(owner);

        mvc.perform(delete(api).session(MemberSessions.signUpAs(mvc, "손님"))).andExpect(status().isForbidden());
        mvc.perform(delete(api)).andExpect(status().isUnauthorized());

        assertStillThere(api);
    }

    @Test
    void CSRF_토큰이_없거나_다른_출처에서_온_삭제는_거절한다() throws Exception {
        MockHttpSession owner = MemberSessions.signUpAs(mvc, "주인");
        String api = register(owner);

        TestWeb.mvcWithoutCsrf(context).perform(delete(api).session(owner)).andExpect(status().isForbidden());
        // 브라우저가 DELETE 전에 보내는 사전 요청: /api/** 는 다른 출처에 GET 만 연다
        mvc.perform(options(api).header("Origin", "https://evil.example")
                        .header("Access-Control-Request-Method", "DELETE"))
                .andExpect(status().isForbidden());

        assertStillThere(api);
    }

    @Test
    void 로그인_유지_쿠키만_있어도_되고_쓰지_못할_세션을_만들지_않는다() throws Exception {
        String api = register(signUp("remembered202"));
        Cookie remembered = mvc.perform(post("/login").header("User-Agent", "Mozilla/5.0 TadakLiveApp (macos)")
                        .param("username", "remembered202").param("password", "password1"))
                .andReturn().getResponse().getCookie("remember-me");

        mvc.perform(get(api + "/ownership").cookie(remembered))
                .andExpect(content().json(MINE, JsonCompareMode.STRICT))
                .andExpect(result -> assertThat(result.getRequest().getSession(false)).isNull());
        mvc.perform(delete(api).cookie(remembered))
                .andExpect(status().isNoContent())
                .andExpect(result -> assertThat(result.getRequest().getSession(false)).isNull());
    }

    @Test
    void 이용_정지된_회원의_남은_세션은_401이고_세션_정리는_다음_화면에_맡긴다() throws Exception {
        MockHttpSession owner = signUp("suspended202");
        String api = register(owner);
        members.suspend(members.findByLoginId("suspended202").orElseThrow().getId());

        // 앱은 Set-Cookie 를 버리므로 여기서 CSRF 쿠키를 바꾸면 웹뷰가 모른다(#187)
        mvc.perform(delete(api).session(owner))
                .andExpect(status().isUnauthorized())
                .andExpect(cookie().doesNotExist("XSRF-TOKEN"));

        assertThat(owner.isInvalid()).isFalse();
        assertStillThere(api);
    }

    /** 외부 영상으로 다시 보기를 올리고 그 API 주소(/api/broadcasts/{id})를 돌려준다. */
    private String register(MockHttpSession session) throws Exception {
        return "/api" + mvc.perform(multipart("/broadcasts").session(session)
                        .param("title", "내 영상").param("videoUrl", "https://cdn.example.com/vod/x.mp4"))
                .andExpect(status().is3xxRedirection())
                .andReturn().getResponse().getRedirectedUrl();
    }

    /** 정해 둔 아이디로 가입하고 로그인된 세션을 돌려준다. */
    private MockHttpSession signUp(String loginId) throws Exception {
        return (MockHttpSession) mvc.perform(post("/signup")
                        .param("loginId", loginId).param("password", "password1").param("nickname", loginId)
                        .param("agreeTerms", "true"))
                .andReturn().getRequest().getSession(false);
    }

    /** 웹 상세 화면이 여전히 열리는지 본다. */
    private void assertStillThere(String api) throws Exception {
        mvc.perform(get(api.substring("/api".length()))).andExpect(status().isOk());
    }
}
