package kr.devcourse.chzzk;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import kr.devcourse.chzzk.comment.BroadcastKind;
import kr.devcourse.chzzk.comment.CommentService;
import kr.devcourse.chzzk.report.ReportService;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.context.WebApplicationContext;

/**
 * 신고·차단·운영자 처리(SPEC-ugc-moderation.md) 웹 테스트. 실제 보안 필터 체인을 거친다.
 * 탈퇴와의 관계(가정 10)도 보므로 탈퇴 기능을 켠 설정으로 띄운다.
 */
@SpringBootTest(properties = "chzzk.account.deletion-enabled=true")
class ModerationWebTest {

    /** MemberSessions 가 가입에 쓰는 비밀번호(탈퇴할 때 다시 넣는다). */
    static final String PASSWORD = "password1";

    @TempDir
    static Path dataDir;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("chzzk.data-dir", dataDir::toString);
    }

    @Autowired
    WebApplicationContext context;
    @Autowired
    CommentService comments;
    @Autowired
    ReportService reports;

    MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = TestWeb.mvc(context);
    }

    /** session 회원의 녹화방송을 등록하고 번호를 돌려준다. */
    Long recordedBy(MockHttpSession owner, String title) throws Exception {
        String url = mvc.perform(post("/broadcasts").session(owner).param("title", title)
                        .param("videoUrl", "https://example.com/v.mp4"))
                .andReturn().getResponse().getRedirectedUrl();
        return Long.valueOf(url.substring(url.lastIndexOf('/') + 1));
    }

    /** session 회원의 라이브 방송을 시작하고 번호를 돌려준다. */
    Long liveBy(MockHttpSession owner) throws Exception {
        String json = mvc.perform(post("/live").session(owner).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"신고 받을 라이브\"}"))
                .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(json, "$.id")).longValue();
    }

    /** 녹화방송에 댓글을 쓰고 그 댓글 번호를 돌려준다. */
    Long commentOn(Long recordedId, MockHttpSession author, String body) throws Exception {
        mvc.perform(post("/broadcasts/" + recordedId + "/comments").session(author).param("body", body))
                .andExpect(status().is3xxRedirection());
        return comments.list(BroadcastKind.RECORDED, recordedId, null).stream()
                .filter(c -> c.body().equals(body)).findFirst().orElseThrow().id();
    }

    MockHttpServletRequestBuilder report(MockHttpSession reporter, String type, Long id) {
        return post("/reports").session(reporter).param("type", type).param("id", String.valueOf(id))
                .param("reason", "SPAM").param("description", "광고 같아요");
    }

    String page(MockHttpSession session, String url) throws Exception {
        MockHttpServletRequestBuilder request = session == null ? get(url) : get(url).session(session);
        return mvc.perform(request).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    // ---------- 신고(#79) ----------

    @Test
    void 비로그인으로_신고_화면을_열거나_신고하면_로그인_화면으로_간다() throws Exception {
        mvc.perform(get("/reports/new").param("type", "RECORDED").param("id", "1")).andExpect(redirectedUrl("/login"));
        mvc.perform(post("/reports").param("type", "RECORDED").param("id", "1").param("reason", "SPAM"))
                .andExpect(redirectedUrl("/login"));
    }

    @Test
    void 남의_댓글_녹화방송_라이브_회원을_신고할_수_있다() throws Exception {
        MockHttpSession owner = MemberSessions.signUpAs(mvc, "방송하는이");
        MockHttpSession writer = MemberSessions.signUpAs(mvc, "댓글쓴이");
        MockHttpSession reporter = MemberSessions.signUpAs(mvc, "신고하는이");
        Long recordedId = recordedBy(owner, "신고 받을 방송");
        Long liveId = liveBy(owner);
        Long commentId = commentOn(recordedId, writer, "신고 받을 댓글");
        long before = reports.openCount();

        // 신고가 끝나면 보던 화면으로 돌아가 접수 안내를 본다
        mvc.perform(report(reporter, "COMMENT", commentId))
                .andExpect(redirectedUrl("/broadcasts/" + recordedId + "?reported#comments"));
        mvc.perform(report(reporter, "COMMENT_AUTHOR", commentId))
                .andExpect(redirectedUrl("/broadcasts/" + recordedId + "?reported#comments"));
        mvc.perform(report(reporter, "RECORDED", recordedId)).andExpect(redirectedUrl("/broadcasts/" + recordedId + "?reported"));
        mvc.perform(report(reporter, "LIVE", liveId)).andExpect(redirectedUrl("/live/" + liveId + "?reported"));
        mvc.perform(report(reporter, "BROADCAST_OWNER", recordedId))
                .andExpect(redirectedUrl("/broadcasts/" + recordedId + "?reported"));

        assertThat(reports.openCount()).isEqualTo(before + 5);
        assertThat(page(reporter, "/broadcasts/" + recordedId + "?reported")).contains("신고를 접수했습니다");
    }

    @Test
    void 신고_화면은_무엇을_신고하는지와_사유를_보여_준다() throws Exception {
        MockHttpSession owner = MemberSessions.signUpAs(mvc, "화면방송자");
        MockHttpSession reporter = MemberSessions.signUpAs(mvc, "화면신고자");
        Long recordedId = recordedBy(owner, "미리보기 방송");
        Long commentId = commentOn(recordedId, owner, "미리보기 댓글");

        assertThat(page(reporter, "/reports/new?type=COMMENT&id=" + commentId))
                .contains("미리보기 댓글", "스팸·광고", "혐오·괴롭힘", "성적인 콘텐츠", "폭력·위험", "기타");
        assertThat(page(reporter, "/reports/new?type=RECORDED&id=" + recordedId)).contains("미리보기 방송");
        // 회원 신고는 닉네임을 보여 준다(번호는 보여 주지 않는다)
        assertThat(page(reporter, "/reports/new?type=COMMENT_AUTHOR&id=" + commentId)).contains("화면방송자");
    }

    @Test
    void 같은_대상을_두_번_신고하면_이미_신고했다고_안내한다() throws Exception {
        MockHttpSession owner = MemberSessions.signUpAs(mvc, "두번방송자");
        MockHttpSession reporter = MemberSessions.signUpAs(mvc, "두번신고자");
        Long recordedId = recordedBy(owner, "두 번 신고 받을 방송");
        Long liveId = liveBy(owner);
        mvc.perform(report(reporter, "RECORDED", recordedId)).andExpect(status().is3xxRedirection());
        mvc.perform(report(reporter, "BROADCAST_OWNER", recordedId)).andExpect(status().is3xxRedirection());
        long before = reports.openCount();

        String again = mvc.perform(report(reporter, "RECORDED", recordedId)).andExpect(status().isBadRequest())
                .andReturn().getResponse().getContentAsString();
        assertThat(again).contains("이미 신고한 대상입니다");
        // 같은 회원이면 어느 방송·댓글을 거쳐 신고하든 같은 대상이다
        mvc.perform(report(reporter, "LIVE_OWNER", liveId)).andExpect(status().isBadRequest());
        // 신고 화면을 다시 열어도 같은 안내를 본다(양식을 다 채운 뒤에야 알게 하지 않는다)
        mvc.perform(get("/reports/new").session(reporter).param("type", "RECORDED").param("id", String.valueOf(recordedId)))
                .andExpect(status().isBadRequest());
        assertThat(reports.openCount()).isEqualTo(before);

        // 다른 회원은 같은 대상을 신고할 수 있다
        mvc.perform(report(MemberSessions.signUpAs(mvc, "다른신고자"), "RECORDED", recordedId))
                .andExpect(status().is3xxRedirection());
    }

    @Test
    void 자기_댓글_방송_자기_자신은_신고할_수_없다() throws Exception {
        MockHttpSession me = MemberSessions.signUpAs(mvc, "자기신고자");
        Long recordedId = recordedBy(me, "내 방송");
        Long liveId = liveBy(me);
        Long commentId = commentOn(recordedId, me, "내 댓글");
        long before = reports.openCount();

        for (String[] target : new String[][] {{"COMMENT", "" + commentId}, {"COMMENT_AUTHOR", "" + commentId},
                {"RECORDED", "" + recordedId}, {"BROADCAST_OWNER", "" + recordedId}, {"LIVE", "" + liveId},
                {"LIVE_OWNER", "" + liveId}}) {
            String html = mvc.perform(report(me, target[0], Long.valueOf(target[1]))).andExpect(status().isBadRequest())
                    .andReturn().getResponse().getContentAsString();
            assertThat(html).as(target[0]).contains("내 콘텐츠나 나 자신은 신고할 수 없습니다");
        }
        assertThat(reports.openCount()).isEqualTo(before);
    }

    @Test
    void 없는_대상을_신고하면_404이고_사유가_없거나_설명이_길면_400이다() throws Exception {
        MockHttpSession owner = MemberSessions.signUpAs(mvc, "검증방송자");
        MockHttpSession reporter = MemberSessions.signUpAs(mvc, "검증신고자");
        Long recordedId = recordedBy(owner, "검증 방송");
        long before = reports.openCount();

        mvc.perform(report(reporter, "RECORDED", 999_999L)).andExpect(status().isNotFound());
        mvc.perform(report(reporter, "COMMENT", 999_999L)).andExpect(status().isNotFound());
        mvc.perform(get("/reports/new").session(reporter).param("type", "LIVE").param("id", "999999"))
                .andExpect(status().isNotFound());
        mvc.perform(post("/reports").session(reporter).param("type", "RECORDED").param("id", "" + recordedId))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/reports").session(reporter).param("type", "RECORDED").param("id", "" + recordedId)
                        .param("reason", "SPAM").param("description", "가".repeat(201)))
                .andExpect(status().isBadRequest());
        assertThat(reports.openCount()).isEqualTo(before);

        // 설명은 선택이고 200자까지 된다. 브라우저는 줄바꿈을 CRLF 로 보내지만 화면(maxlength)처럼 한 글자로 센다
        mvc.perform(post("/reports").session(reporter).param("type", "RECORDED").param("id", "" + recordedId)
                        .param("reason", "OTHER").param("description", "가".repeat(197) + "\r\n\r\n\r\n"+ "나"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/reports").session(reporter).param("type", "RECORDED").param("id", "" + recordedId)
                        .param("reason", "OTHER").param("description", "가".repeat(196) + "\r\n\r\n\r\n" + "나"))
                .andExpect(status().is3xxRedirection());
    }

    @Test
    void 남의_댓글과_방송에만_신고_링크가_있고_회원_번호_대신_댓글_방송_번호를_쓴다() throws Exception {
        MockHttpSession owner = MemberSessions.signUpAs(mvc, "링크방송자");
        MockHttpSession viewer = MemberSessions.signUpAs(mvc, "링크시청자");
        Long recordedId = recordedBy(owner, "링크 방송");
        Long liveId = liveBy(owner);
        Long ownersComment = commentOn(recordedId, owner, "방송자 댓글");
        Long viewersComment = commentOn(recordedId, viewer, "시청자 댓글");

        String asViewer = page(viewer, "/broadcasts/" + recordedId);
        assertThat(asViewer).contains("/reports/new?type=COMMENT&amp;id=" + ownersComment,
                "/reports/new?type=COMMENT_AUTHOR&amp;id=" + ownersComment,
                "/reports/new?type=RECORDED&amp;id=" + recordedId,
                "/reports/new?type=BROADCAST_OWNER&amp;id=" + recordedId);
        // 내 댓글에는 신고 링크가 없다
        assertThat(asViewer).doesNotContain("type=COMMENT&amp;id=" + viewersComment,
                "type=COMMENT_AUTHOR&amp;id=" + viewersComment);
        assertThat(page(viewer, "/live/" + liveId)).contains("/reports/new?type=LIVE&amp;id=" + liveId,
                "/reports/new?type=LIVE_OWNER&amp;id=" + liveId);

        // 소유자 화면에는 자기 방송 신고 링크가 없다
        String asOwner = page(owner, "/broadcasts/" + recordedId);
        assertThat(asOwner).doesNotContain("type=RECORDED&amp;id=", "type=BROADCAST_OWNER&amp;id=",
                "type=COMMENT&amp;id=" + ownersComment);
        assertThat(page(owner, "/live/" + liveId)).doesNotContain("type=LIVE&amp;id=", "type=LIVE_OWNER&amp;id=");
        // 회원을 직접 가리키는 신고 종류는 화면에 없다: 회원 번호를 내보내지 않는다(CODING_STANDARDS "화면")
        assertThat(asViewer).doesNotContain("type=MEMBER");
        mvc.perform(get("/reports/new").session(viewer).param("type", "MEMBER").param("id", "1"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void 라이브_화면이_다시_그리는_댓글에도_신고_링크가_같은_모양으로_붙는다() throws Exception {
        MockHttpSession owner = MemberSessions.signUpAs(mvc, "스크립트방송자");
        Long liveId = liveBy(owner);

        // 자바스크립트가 서버 렌더링과 같은 주소를 만든다(CODING_STANDARDS "화면": 두 렌더링은 같은 형식)
        assertThat(page(owner, "/live/" + liveId)).contains("'/reports/new?type=COMMENT&id='", "'/reports/new?type=COMMENT_AUTHOR&id='");
    }

    @Test
    void 신고당한_사람에게는_누가_신고했는지_보이지_않는다() throws Exception {
        MockHttpSession owner = MemberSessions.signUpAs(mvc, "신고당한이");
        MockHttpSession reporter = MemberSessions.signUpAs(mvc, "조용한신고자");
        Long recordedId = recordedBy(owner, "신고당한 방송");
        Long commentId = commentOn(recordedId, owner, "신고당한 댓글");
        mvc.perform(report(reporter, "RECORDED", recordedId)).andExpect(status().is3xxRedirection());
        mvc.perform(report(reporter, "COMMENT", commentId)).andExpect(status().is3xxRedirection());
        mvc.perform(report(reporter, "BROADCAST_OWNER", recordedId)).andExpect(status().is3xxRedirection());

        // 신고당한 사람이 볼 수 있는 화면 어디에도 신고자 닉네임이나 신고 사실이 없다
        for (String url : List.of("/broadcasts/" + recordedId, "/account", "/broadcasts")) {
            assertThat(page(owner, url)).as(url).doesNotContain("조용한신고자", "신고됨", "광고 같아요");
        }
    }

    @Test
    void 신고한_회원이_탈퇴하면_그_신고는_지워지고_신고당한_회원이_탈퇴하면_회원_신고가_닫힌다() throws Exception {
        MockHttpSession owner = MemberSessions.signUpAs(mvc, "탈퇴할방송자");
        MockHttpSession leavingReporter = MemberSessions.signUpAs(mvc, "탈퇴할신고자");
        MockHttpSession stayingReporter = MemberSessions.signUpAs(mvc, "남는신고자");
        Long recordedId = recordedBy(owner, "탈퇴 전 방송");
        mvc.perform(report(leavingReporter, "RECORDED", recordedId)).andExpect(status().is3xxRedirection());
        mvc.perform(report(stayingReporter, "BROADCAST_OWNER", recordedId)).andExpect(status().is3xxRedirection());
        long before = reports.openCount();

        // 신고한 회원의 탈퇴: 그 회원이 한 신고는 그 회원의 데이터라 지운다(스펙 가정 10)
        mvc.perform(post("/account/delete").session(leavingReporter).param("password", PASSWORD))
                .andExpect(redirectedUrl("/broadcasts?deleted"));
        assertThat(reports.openCount()).isEqualTo(before - 1);

        // 신고당한 회원의 탈퇴: 처리할 대상이 없어졌으니 그 회원을 향한 신고를 닫는다
        mvc.perform(post("/account/delete").session(owner).param("password", PASSWORD))
                .andExpect(redirectedUrl("/broadcasts?deleted"));
        assertThat(reports.openCount()).isEqualTo(before - 2);
    }

    @Test
    void 처리방침은_신고로_저장하는_정보를_적는다() throws Exception {
        assertThat(page(null, "/privacy")).contains("신고한 회원, 신고 대상, 사유, 설명, 신고 시각");
    }

    // ---------- 모듈 경계 ----------

    /**
     * 의존은 한 방향(CODING_STANDARDS "모듈 경계"): report(위 층)는 도메인과 moderation 을 부르고 아무도 report 를 import 하지 않는다.
     * moderation(아래 층)은 어떤 도메인도 import 하지 않는다. 누가 반대 방향 import 를 더하면 순환이 생기므로 여기서 알린다.
     */
    @Test
    void 아무도_report를_import하지_않고_moderation은_어떤_도메인도_import하지_않는다() throws Exception {
        Path main = Path.of("src/main/java/kr/devcourse/chzzk");
        try (Stream<Path> files = Files.walk(main)) {
            for (Path file : files.filter(f -> f.toString().endsWith(".java")).toList()) {
                String source = Files.readString(file);
                String packageName = main.relativize(file).getName(0).toString();
                if (!packageName.equals("report")) {
                    assertThat(source).as(file.toString()).doesNotContain("import kr.devcourse.chzzk.report.");
                }
                if (packageName.equals("moderation")) {
                    assertThat(source).as(file.toString())
                            .doesNotContainPattern("import kr\\.devcourse\\.chzzk\\.(?!moderation\\.)");
                }
            }
        }
    }
}
