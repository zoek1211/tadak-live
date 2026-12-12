package kr.devcourse.chzzk;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.file.Path;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.context.WebApplicationContext;

/**
 * 금지어 필터를 쓰는 네 곳(댓글 본문, 녹화방송 제목, 라이브 제목, 닉네임)은 저장 전에 검사해 거절한다(SPEC-ugc-moderation.md 가정 4).
 * 대소문자·공백을 섞은 우회도 막고, 거절 안내에는 걸린 단어를 넣지 않는다(우회 학습 방지).
 */
@SpringBootTest
class BannedWordsWebTest {

    static final String MESSAGE = "사용할 수 없는 표현이 있습니다. 잘못 걸렸다면 support@zoek.im으로 알려 주세요";
    /** 실제 목록(banned-words.txt)에 있는 단어를 대소문자·공백을 섞어 쓴 것. */
    static final String DISGUISED = "F u C k";

    @TempDir
    static Path dataDir;

    @org.springframework.test.context.DynamicPropertySource
    static void properties(org.springframework.test.context.DynamicPropertyRegistry registry) {
        registry.add("chzzk.data-dir", dataDir::toString);
    }

    @Autowired
    WebApplicationContext context;

    MockMvc mvc;
    MockHttpSession member;

    @BeforeEach
    void setUp() throws Exception {
        mvc = TestWeb.mvc(context);
        member = MemberSessions.signUpAs(mvc, "모닥불지기");
    }

    /** 녹화방송을 등록하고 상세 주소를 돌려준다. */
    String register(String title) throws Exception {
        return mvc.perform(multipart("/broadcasts").session(member)
                        .param("title", title).param("videoUrl", "https://cdn.example.com/vod/x.mp4"))
                .andExpect(status().is3xxRedirection())
                .andReturn().getResponse().getRedirectedUrl();
    }

    @Test
    void 금지어가_든_댓글은_저장하지_않는다() throws Exception {
        String detailUrl = register("댓글 받을 방송");
        MvcResult rejected = mvc.perform(post(detailUrl + "/comments").session(member).param("body", "이건 " + DISGUISED + " 이다"))
                .andExpect(status().isBadRequest()).andReturn();
        assertThat(rejected.getResponse().getContentAsString()).contains(MESSAGE);

        String comments = mvc.perform(get(detailUrl + "/comments").accept(MediaType.APPLICATION_JSON))
                .andReturn().getResponse().getContentAsString();
        assertThat(comments).doesNotContain(DISGUISED);
    }

    @Test
    void 댓글을_고쳐서_금지어를_넣을_수도_없다() throws Exception {
        String detailUrl = register("고칠 댓글 방송");
        mvc.perform(post(detailUrl + "/comments").session(member).param("body", "처음엔 착한 댓글"))
                .andExpect(status().is3xxRedirection());
        String json = mvc.perform(get(detailUrl + "/comments").accept(MediaType.APPLICATION_JSON))
                .andReturn().getResponse().getContentAsString();
        String id = json.replaceAll("(?s).*\"id\"\\s*:\\s*(\\d+).*", "$1");

        mvc.perform(post("/comments/" + id + "/edit").session(member).param("body", DISGUISED))
                .andExpect(status().isBadRequest());
        assertThat(mvc.perform(get(detailUrl + "/comments").accept(MediaType.APPLICATION_JSON))
                .andReturn().getResponse().getContentAsString()).contains("처음엔 착한 댓글");
    }

    @Test
    void 금지어가_든_녹화방송_제목은_등록도_수정도_안_된다() throws Exception {
        MvcResult rejected = mvc.perform(multipart("/broadcasts").session(member)
                        .param("title", DISGUISED + " 방송").param("videoUrl", "https://cdn.example.com/vod/y.mp4"))
                .andExpect(status().isBadRequest()).andReturn();
        assertThat(rejected.getResponse().getContentAsString()).contains(MESSAGE);
        assertThat(mvc.perform(get("/broadcasts")).andReturn().getResponse().getContentAsString())
                .doesNotContain(DISGUISED + " 방송");

        String detailUrl = register("멀쩡한 제목");
        mvc.perform(post(detailUrl + "/edit").session(member).param("title", "씨 발 제목"))
                .andExpect(status().isBadRequest());
        assertThat(mvc.perform(get(detailUrl)).andReturn().getResponse().getContentAsString()).contains("멀쩡한 제목");
    }

    @Test
    void 금지어가_든_라이브_제목으로는_시작하지_못하고_안내에_단어가_없다() throws Exception {
        MvcResult rejected = mvc.perform(post("/live").session(member).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"" + DISGUISED + " 라이브\"}"))
                .andExpect(status().isBadRequest()).andReturn();
        // JSON 응답은 입력을 되돌려 보내지 않으므로 응답 전체에 단어가 없어야 한다.
        String body = rejected.getResponse().getContentAsString();
        assertThat(body).contains(MESSAGE);
        assertThat(body.toLowerCase().replace(" ", "")).doesNotContain("fuck");
    }

    @Test
    void 금지어가_든_닉네임으로는_가입하지_못한다() throws Exception {
        String loginId = "banned" + System.nanoTime() % 100000 + "x";
        MvcResult rejected = mvc.perform(post("/signup").param("loginId", loginId).param("password", "password1")
                        .param("nickname", "병 신").param("agreeTerms", "true"))
                .andExpect(status().isBadRequest()).andReturn();
        assertThat(rejected.getResponse().getContentAsString()).contains(MESSAGE);
        mvc.perform(post("/login").param("username", loginId).param("password", "password1"))
                .andExpect(redirectedUrl("/login?error"));
    }

    @Test
    void 닉네임_길이_오류와_금지어_오류를_한_번에_보여_준다() throws Exception {
        // 21자 이상이면서 금지어가 든 닉네임: 길이를 고친 뒤에야 금지어 오류를 처음 보지 않게 두 이유를 함께 보인다.
        String body = mvc.perform(post("/signup").param("loginId", "banned" + System.nanoTime() % 100000 + "y")
                        .param("password", "password1").param("nickname", "병신" + "가".repeat(20)).param("agreeTerms", "true"))
                .andExpect(status().isBadRequest())
                .andReturn().getResponse().getContentAsString();
        assertThat(body).contains("닉네임은 2~20자여야 합니다.", MESSAGE);
    }

    @Test
    void 정상_입력은_그대로_저장된다() throws Exception {
        String detailUrl = register("시발역에서 출발하는 불멍");
        mvc.perform(post(detailUrl + "/comments").session(member).param("body", "보지 마세요, 잠을 자지 않게 돼요"))
                .andExpect(status().is3xxRedirection());
        String started = mvc.perform(post("/live").session(member).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"애자일 개발 라이브\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        // 켜 둔 라이브는 방송자 접속 대기 타이머가 테스트가 끝난 뒤(DB가 닫힌 뒤) 울리므로 바로 끈다.
        String liveId = started.replaceAll("\\D+", "");
        mvc.perform(post("/live/" + liveId + "/end").session(member)).andExpect(status().is2xxSuccessful());
    }
}
