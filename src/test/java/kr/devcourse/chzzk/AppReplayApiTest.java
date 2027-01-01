package kr.devcourse.chzzk;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import kr.devcourse.chzzk.report.ReportReason;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.context.WebApplicationContext;

/** 앱의 다시 보기 화면이 쓰는 API(댓글·제목 수정·신고·차단). 계약: SPEC-broadcast-api.md */
@SpringBootTest
class AppReplayApiTest {

    @TempDir
    static Path dataDir;

    @DynamicPropertySource
    static void dataDir(DynamicPropertyRegistry registry) {
        registry.add("chzzk.data-dir", dataDir::toString);
    }

    @Autowired
    WebApplicationContext context;

    MockMvc mvc;
    MockHttpSession owner;
    MockHttpSession guest;
    /** 주인이 올린 다시 보기의 번호와 API 주소. */
    long id;
    String api;

    @BeforeEach
    void setUp() throws Exception {
        mvc = TestWeb.mvc(context);
        owner = MemberSessions.signUpAs(mvc, "주인");
        guest = MemberSessions.signUpAs(mvc, "손님");
        String page = mvc.perform(multipart("/broadcasts").session(owner)
                        .param("title", "내 영상").param("videoUrl", "https://cdn.example.com/vod/x.mp4"))
                .andReturn().getResponse().getRedirectedUrl();
        api = "/api" + page;
        id = Long.parseLong(page.substring(page.lastIndexOf('/') + 1));
    }

    @Test
    void 댓글은_누구나_읽고_내_댓글만_mine_이다() throws Exception {
        write(guest, "안녕").andExpect(status().isNoContent());

        mvc.perform(get(api + "/comments"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", containsString("no-store")))
                .andExpect(jsonPath("$.loggedIn").value(false))
                .andExpect(jsonPath("$.comments[0].body").value("안녕"))
                .andExpect(jsonPath("$.comments[0].authorNickname").value("손님"))
                .andExpect(jsonPath("$.comments[0].mine").value(false))
                .andExpect(result -> assertThat(result.getRequest().getSession(false)).isNull());
        mvc.perform(get(api + "/comments").session(guest))
                .andExpect(jsonPath("$.loggedIn").value(true))
                .andExpect(jsonPath("$.comments[0].mine").value(true));
        mvc.perform(get("/api/broadcasts/999999/comments")).andExpect(status().isNotFound());
    }

    @Test
    void 댓글은_쓴_사람만_고치고_지운다() throws Exception {
        write(guest, "처음");
        String comment = "/api/comments/" + firstCommentId();

        send(patch(comment), owner, "{\"body\":\"남의 것\"}").andExpect(status().isForbidden());
        mvc.perform(delete(comment).session(owner)).andExpect(status().isForbidden());
        send(patch(comment), guest, "{\"body\":\"고침\"}").andExpect(status().isNoContent());
        mvc.perform(get(api + "/comments"))
                .andExpect(jsonPath("$.comments[0].body").value("고침"))
                .andExpect(jsonPath("$.comments[0].updatedAt").isNotEmpty());

        mvc.perform(delete(comment).session(guest)).andExpect(status().isNoContent());
        mvc.perform(delete(comment).session(guest)).andExpect(status().isNotFound());
        mvc.perform(get(api + "/comments")).andExpect(jsonPath("$.comments").isEmpty());
    }

    @Test
    void 규칙에_어긋나면_보일_이유를_준다() throws Exception {
        write(guest, " ").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("댓글 내용을 입력해 주세요."));
        send(post(api + "/comments"), guest, "{}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("댓글 내용을 입력해 주세요."));
        send(patch(api), owner, "{\"title\":\" \"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("제목을 입력해 주세요."));
    }

    @Test
    void 제목은_소유자만_고치고_저장한_제목을_돌려준다() throws Exception {
        send(patch(api), guest, "{\"title\":\"남의 것\"}").andExpect(status().isForbidden());
        send(patch(api), owner, "{\"title\":\"  새 제목 \"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("새 제목"));
        send(patch("/api/broadcasts/999999"), owner, "{\"title\":\"없음\"}").andExpect(status().isNotFound());
    }

    @Test
    void 신고는_한_번만_받고_내_것은_받지_않는다() throws Exception {
        String spam = report("RECORDED", id, "SPAM");
        send(post("/api/reports"), guest, spam).andExpect(status().isNoContent());
        send(post("/api/reports"), guest, spam).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").isNotEmpty());
        send(post("/api/reports"), owner, spam).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").isNotEmpty());
        send(post("/api/reports"), guest, report("RECORDED", 999999, "SPAM")).andExpect(status().isNotFound());
        // 종류가 빠지거나 모르는 값이면 서버 오류가 아니라 400 이다
        send(post("/api/reports"), guest, "{\"id\":1}").andExpect(status().isBadRequest());
        send(post("/api/reports"), guest, report("NOPE", id, "SPAM")).andExpect(status().isBadRequest());
    }

    @Test
    void 차단하면_그_회원의_댓글이_내게만_보이지_않는다() throws Exception {
        write(guest, "손님 말");
        String block = "{\"type\":\"COMMENT_AUTHOR\",\"id\":" + firstCommentId() + "}";

        send(post("/api/blocks"), guest, block).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("나 자신은 차단할 수 없습니다."));
        send(post("/api/blocks"), owner, block).andExpect(status().isNoContent());
        send(post("/api/blocks"), owner, block).andExpect(status().isNoContent());

        mvc.perform(get(api + "/comments").session(owner)).andExpect(jsonPath("$.comments").isEmpty());
        mvc.perform(get(api + "/comments")).andExpect(jsonPath("$.comments.length()").value(1));
        send(post("/api/blocks"), owner, "{\"type\":\"RECORDED\",\"id\":" + id + "}").andExpect(status().isBadRequest());
    }

    /** 앱은 신고 사유를 따로 들고 있다. 서버에서 사유를 더하거나 이름을 바꾸고 앱을 잊으면 여기서 알린다. */
    @Test
    void 앱의_신고_사유가_서버와_순서까지_같다() throws Exception {
        String app = Files.readString(Path.of("desktop/src/replay-api.ts"));
        String server = Arrays.stream(ReportReason.values())
                .map(reason -> "  [\"" + reason.name() + "\", \"" + reason.label() + "\"],\n")
                .collect(Collectors.joining());
        assertThat(app).contains("= [\n" + server + "];");
    }

    /** 앱은 리다이렉트를 따르지 않으므로 로그인 화면으로 보내지 않고 401 로 답한다. */
    @Test
    void 비로그인의_변경은_모두_401이고_토큰이_없으면_403이다() throws Exception {
        write(guest, "그대로");
        long comment = firstCommentId();
        for (MockHttpServletRequestBuilder request : changes(comment)) {
            mvc.perform(request).andExpect(status().isUnauthorized());
        }
        for (MockHttpServletRequestBuilder request : changes(comment)) {
            TestWeb.mvcWithoutCsrf(context).perform(request.session(guest)).andExpect(status().isForbidden());
        }
        mvc.perform(get(api + "/comments")).andExpect(jsonPath("$.comments[0].body").value("그대로"));
    }

    /** 앱이 Set-Cookie 를 버리므로, 되살린 로그인으로 불러도 쓰지 못할 세션을 만들지 않는다(SecurityConfig.APP_CALLS). */
    @Test
    void 로그인_유지_쿠키로_불러도_세션을_만들지_않는다() throws Exception {
        mvc.perform(post("/signup").param("loginId", "remembered214").param("password", "password1")
                .param("nickname", "기억").param("agreeTerms", "true"));
        Cookie remembered = mvc.perform(post("/login").header("User-Agent", "Mozilla/5.0 TadakLiveApp (ios)")
                        .param("username", "remembered214").param("password", "password1"))
                .andReturn().getResponse().getCookie("remember-me");
        write(guest, "대상");
        long comment = firstCommentId();

        for (MockHttpServletRequestBuilder request : changes(comment)) {
            mvc.perform(request.cookie(remembered)).andExpect(result -> {
                assertThat(result.getResponse().getStatus()).isNotEqualTo(401);
                assertThat(result.getRequest().getSession(false)).isNull();
            });
        }
        mvc.perform(get(api + "/comments").cookie(remembered))
                .andExpect(jsonPath("$.loggedIn").value(true))
                .andExpect(result -> assertThat(result.getRequest().getSession(false)).isNull());
    }

    /** 이 화면이 보내는 변경 요청 전부. 요청 객체는 한 번만 쓸 수 있어 부를 때마다 새로 만든다. */
    private List<MockHttpServletRequestBuilder> changes(long comment) {
        return List.of(
                json(patch(api), "{\"title\":\"새 제목\"}"),
                json(post(api + "/comments"), "{\"body\":\"새 댓글\"}"),
                json(patch("/api/comments/" + comment), "{\"body\":\"고침\"}"),
                delete("/api/comments/" + comment),
                json(post("/api/reports"), report("RECORDED", id, "SPAM")),
                json(post("/api/blocks"), "{\"type\":\"BROADCAST_OWNER\",\"id\":" + id + "}"));
    }

    private ResultActions write(MockHttpSession session, String body) throws Exception {
        return send(post(api + "/comments"), session, "{\"body\":\"" + body + "\"}");
    }

    private ResultActions send(MockHttpServletRequestBuilder request, MockHttpSession session, String body) throws Exception {
        return mvc.perform(json(request, body).session(session));
    }

    private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder request, String body) {
        return request.contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private static String report(String type, long id, String reason) {
        return "{\"type\":\"" + type + "\",\"id\":" + id + ",\"reason\":\"" + reason + "\"}";
    }

    private long firstCommentId() throws Exception {
        String json = mvc.perform(get(api + "/comments")).andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(json, "$.comments[0].id")).longValue();
    }
}
