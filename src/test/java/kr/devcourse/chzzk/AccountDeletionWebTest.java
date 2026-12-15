package kr.devcourse.chzzk;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.file.Path;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.context.WebApplicationContext;

/**
 * 회원 탈퇴(SPEC-account-deletion.md) 웹 테스트. 탈퇴 기능은 설정 chzzk.account.deletion-enabled 로 켜고 끈다(기본 꺼짐):
 * 작업마다 병합하면 바로 배포되므로, 방송 정리·세션 끊기가 다 들어가기 전에는 탈퇴 입구를 숨긴다(스펙 가정 5).
 * 그래서 꺼진 경우와 켜진 경우를 서로 다른 스프링 컨텍스트(중첩 클래스)로 확인한다.
 */
class AccountDeletionWebTest {

    private static final AtomicInteger SEQ = new AtomicInteger();
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    @TempDir
    static Path dataDir;

    /** 아이디가 다른 테스트와 겹치지 않게 번호를 붙인다(가입 규칙: 영문 소문자·숫자 4~20자). */
    static String newLoginId() {
        return "acct" + SEQ.incrementAndGet() + "x";
    }

    /** 가입하고(가입하면 바로 로그인된다) 그 세션을 돌려준다. */
    static MockHttpSession signUp(MockMvc mvc, String loginId, String nickname) throws Exception {
        return (MockHttpSession) mvc.perform(post("/signup")
                        .param("loginId", loginId).param("password", "password1").param("nickname", nickname)
                        .param("agreeTerms", "true"))
                .andReturn().getRequest().getSession(false);
    }

    /** 탈퇴 기능이 꺼진 기본 설정. 내 정보 화면은 보이되 탈퇴 입구는 없다. */
    @Nested
    @SpringBootTest
    class 탈퇴가_꺼져_있으면 {

        @DynamicPropertySource
        static void properties(DynamicPropertyRegistry registry) {
            registry.add("chzzk.data-dir", () -> dataDir.resolve("off").toString());
        }

        @Autowired
        WebApplicationContext context;

        MockMvc mvc;

        @BeforeEach
        void setUp() {
            mvc = TestWeb.mvc(context);
        }

        @Test
        void 비로그인으로_내_정보를_열면_로그인_화면으로_간다() throws Exception {
            mvc.perform(get("/account"))
                    .andExpect(status().is3xxRedirection())
                    .andExpect(redirectedUrl("/login"));
        }

        @Test
        void 내_정보에_아이디_닉네임_가입일이_보인다() throws Exception {
            String loginId = newLoginId();
            // 가입일은 서비스 기준 시간대(한국)의 날짜로 보인다. 가입이 자정을 걸칠 수 있으므로 가입 전·후의 날짜를 모두 구해
            // 둘 중 하나가 보이면 통과시킨다(가입 뒤에만 구하면 23:59:59 가입 → 00:00:00 계산일 때 어긋나 가끔 실패한다)
            String before = LocalDate.now(SEOUL).toString();
            MockHttpSession me = signUp(mvc, loginId, "정보보기");
            String after = LocalDate.now(SEOUL).toString();

            String html = mvc.perform(get("/account").session(me))
                    .andExpect(status().isOk())
                    .andExpect(content().string(containsString(loginId)))
                    .andExpect(content().string(containsString("정보보기")))
                    .andReturn().getResponse().getContentAsString();
            assertThat(html).containsAnyOf(before, after);
        }

        @Test
        void 비로그인으로_내_정보_아래_경로를_열어도_로그인_화면으로_간다() throws Exception {
            // 보안 필터는 컨트롤러를 찾기 전에 돈다: 탈퇴 경로(#67)가 기댈 /account/** 규칙을 지금 고정한다
            mvc.perform(get("/account/delete")).andExpect(redirectedUrl("/login"));
        }

        @Test
        void 탈퇴가_꺼져_있으면_내_정보에_탈퇴_링크가_없다() throws Exception {
            MockHttpSession me = signUp(mvc, newLoginId(), "링크없음");

            mvc.perform(get("/account").session(me))
                    .andExpect(status().isOk())
                    .andExpect(content().string(not(containsString("/account/delete"))));
        }

        @Test
        void 머리글의_닉네임은_내_정보_링크다() throws Exception {
            MockHttpSession me = signUp(mvc, newLoginId(), "머리글닉");

            String html = mvc.perform(get("/broadcasts").session(me))
                    .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
            // 보장하려는 것만 본다: class 가 member-name 이고 /account 로 가며 글자가 닉네임인 링크. 속성 순서·다른 속성에는 기대지 않는다
            assertThat(html).containsPattern("<a(?=[^>]*class=\"member-name\")(?=[^>]*href=\"/account\")[^>]*>머리글닉</a>");
        }
    }

    /** 탈퇴 기능을 켠 설정(#70 에서 운영에도 켠다). */
    @Nested
    @SpringBootTest(properties = "chzzk.account.deletion-enabled=true")
    class 탈퇴가_켜져_있으면 {

        @DynamicPropertySource
        static void properties(DynamicPropertyRegistry registry) {
            registry.add("chzzk.data-dir", () -> dataDir.resolve("on").toString());
        }

        @Autowired
        WebApplicationContext context;

        MockMvc mvc;

        @BeforeEach
        void setUp() {
            mvc = TestWeb.mvc(context);
        }

        @Test
        void 내_정보에_회원_탈퇴_링크가_있다() throws Exception {
            MockHttpSession me = signUp(mvc, newLoginId(), "링크있음");

            mvc.perform(get("/account").session(me))
                    .andExpect(status().isOk())
                    .andExpect(content().string(containsString("href=\"/account/delete\"")))
                    .andExpect(content().string(containsString("회원 탈퇴")));
        }
    }
}
