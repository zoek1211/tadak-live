package kr.devcourse.chzzk;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.nio.file.Path;
import java.util.List;
import kr.devcourse.chzzk.comment.BroadcastKind;
import kr.devcourse.chzzk.comment.CommentService;
import kr.devcourse.chzzk.live.LiveBroadcastService;
import kr.devcourse.chzzk.member.MemberService;
import kr.devcourse.chzzk.report.ReportService;
import kr.devcourse.chzzk.report.ReportService.OpenReport;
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
import org.springframework.web.context.WebApplicationContext;

/**
 * 운영자 신고 처리 화면(SPEC-ugc-moderation.md 가정 6·7) 웹 테스트.
 *
 * <p>운영자는 설정의 {@code 회원 번호:로그인 아이디} 쌍이라, 앱이 뜨기 전에 번호를 알아야 한다. 그래서 이 클래스만의 빈 DB 에서
 * 가장 먼저 가입한 회원(번호 1)을 운영자로 삼는다: 첫 테스트의 {@code @BeforeEach} 가 다른 가입보다 먼저 가입시키고 번호를 확인한다.
 * ({@code @BeforeAll} + PER_CLASS 로 하면 {@code @TempDir} 가 채워지기 전에 컨텍스트가 떠서 데이터 폴더 설정이 깨진다.)
 */
@SpringBootTest(properties = {
        // 1:adminone = 진짜 운영자. 2:notsecond = 번호만 맞는 쌍. 999:ghostone = 아이디만 맞는 쌍
        "chzzk.moderation.admins=1:adminone, 2:notsecond,999:ghostone",
        "chzzk.account.deletion-enabled=true"})
class AdminReportWebTest {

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
    MemberService members;
    @Autowired
    CommentService comments;
    @Autowired
    LiveBroadcastService lives;
    @Autowired
    ReportService reports;

    MockMvc mvc;
    /** 아래 세 세션은 클래스에서 한 번만 만든다(가입 순서가 회원 번호를 정하므로). */
    static MockHttpSession admin;
    /** 회원 번호는 운영자 쌍(2:notsecond)과 같지만 아이디가 다른 회원. */
    static MockHttpSession sameNumberOnly;
    /** 아이디는 운영자 쌍(999:ghostone)과 같지만 번호가 다른 회원. */
    static MockHttpSession sameLoginIdOnly;

    @BeforeEach
    void signUpAdminFirst() throws Exception {
        mvc = TestWeb.mvc(context);
        if (admin != null) {
            return;
        }
        admin = signUp("adminone", "운영자");
        sameNumberOnly = signUp("secondone", "번호만같은이");
        sameLoginIdOnly = signUp("ghostone", "아이디만같은이");
        // 이 테스트의 전제: 빈 DB 에서 차례로 가입해 번호가 1, 2, 3 이다
        assertThat(members.findByLoginId("adminone").orElseThrow().getId()).isEqualTo(1L);
        assertThat(members.findByLoginId("secondone").orElseThrow().getId()).isEqualTo(2L);
        assertThat(members.findByLoginId("ghostone").orElseThrow().getId()).isNotEqualTo(999L);
    }

    MockHttpSession signUp(String loginId, String nickname) throws Exception {
        return (MockHttpSession) mvc.perform(post("/signup").param("loginId", loginId).param("password", PASSWORD)
                        .param("nickname", nickname).param("agreeTerms", "true"))
                .andExpect(status().is3xxRedirection())
                .andReturn().getRequest().getSession(false);
    }

    Long recordedBy(MockHttpSession owner, String title) throws Exception {
        String url = mvc.perform(post("/broadcasts").session(owner).param("title", title)
                        .param("videoUrl", "https://example.com/v.mp4"))
                .andReturn().getResponse().getRedirectedUrl();
        return Long.valueOf(url.substring(url.lastIndexOf('/') + 1));
    }

    Long liveBy(MockHttpSession owner, String title) throws Exception {
        String json = mvc.perform(post("/live").session(owner).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"" + title + "\"}"))
                .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(json, "$.id")).longValue();
    }

    Long commentOn(Long recordedId, MockHttpSession author, String body) throws Exception {
        mvc.perform(post("/broadcasts/" + recordedId + "/comments").session(author).param("body", body))
                .andExpect(status().is3xxRedirection());
        return comments.list(BroadcastKind.RECORDED, recordedId, null).stream()
                .filter(c -> c.body().equals(body)).findFirst().orElseThrow().id();
    }

    /** 신고하고 그 신고의 번호를 돌려준다. 설명(description)을 테스트마다 다르게 써서 그 신고를 찾는다. */
    Long report(MockHttpSession reporter, String type, Long id, String description) throws Exception {
        mvc.perform(post("/reports").session(reporter).param("type", type).param("id", String.valueOf(id))
                        .param("reason", "HATE").param("description", description))
                .andExpect(status().is3xxRedirection());
        return open(description).id();
    }

    OpenReport open(String description) {
        return reports.open().stream().filter(r -> description.equals(r.description())).findFirst().orElseThrow();
    }

    boolean isOpen(Long reportId) {
        return reports.open().stream().anyMatch(r -> r.id().equals(reportId));
    }

    List<String> commentBodies(Long recordedId) {
        return comments.list(BroadcastKind.RECORDED, recordedId, null).stream()
                .map(CommentService.CommentView::body).toList();
    }

    String adminPage() throws Exception {
        return mvc.perform(get("/admin/reports").session(admin)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    // ---------- 누가 운영자인가 ----------

    @Test
    void 비로그인으로_신고_처리_화면이나_처리_요청을_보내면_로그인_화면으로_간다() throws Exception {
        mvc.perform(get("/admin/reports")).andExpect(redirectedUrl("/login"));
        mvc.perform(post("/admin/reports/1/delete-content")).andExpect(redirectedUrl("/login"));
        mvc.perform(post("/admin/reports/1/dismiss")).andExpect(redirectedUrl("/login"));
    }

    @Test
    void 로그인했지만_운영자가_아니면_403이고_아무것도_처리되지_않는다() throws Exception {
        MockHttpSession owner = MemberSessions.signUpAs(mvc, "권한방송자");
        MockHttpSession member = MemberSessions.signUpAs(mvc, "보통회원");
        Long recordedId = recordedBy(owner, "권한 검사 방송");
        Long reportId = report(member, "RECORDED", recordedId, "권한 검사 신고");

        mvc.perform(get("/admin/reports").session(member)).andExpect(status().isForbidden());
        mvc.perform(post("/admin/reports/" + reportId + "/delete-content").session(member)).andExpect(status().isForbidden());
        mvc.perform(post("/admin/reports/" + reportId + "/dismiss").session(member)).andExpect(status().isForbidden());

        assertThat(isOpen(reportId)).isTrue();
        mvc.perform(get("/broadcasts/" + recordedId)).andExpect(status().isOk());
    }

    @Test
    void 번호만_맞거나_아이디만_맞으면_운영자가_아니다() throws Exception {
        // 번호만 맞음(2:notsecond 인데 이 회원은 2:secondone): DB 를 새로 만들어 번호가 다시 매겨졌을 때 낯선 가입자가 운영자가 되지 않는다
        mvc.perform(get("/admin/reports").session(sameNumberOnly)).andExpect(status().isForbidden());
        // 아이디만 맞음(999:ghostone 인데 이 회원의 번호는 999 가 아님): 운영자가 탈퇴해 풀린 아이디로 새로 가입해도 운영자가 아니다
        mvc.perform(get("/admin/reports").session(sameLoginIdOnly)).andExpect(status().isForbidden());
    }

    // ---------- 목록 ----------

    @Test
    void 운영자는_처리_안_된_신고를_최신순으로_보고_대상_사유_신고_수를_확인한다() throws Exception {
        MockHttpSession owner = MemberSessions.signUpAs(mvc, "목록방송자");
        MockHttpSession first = MemberSessions.signUpAs(mvc, "첫신고자");
        MockHttpSession second = MemberSessions.signUpAs(mvc, "둘째신고자");
        Long recordedId = recordedBy(owner, "목록에 보일 방송 제목");
        Long commentId = commentOn(recordedId, owner, "목록에 보일 댓글 본문");
        report(first, "COMMENT", commentId, "먼저 한 신고");
        report(second, "COMMENT", commentId, "나중에 한 신고");
        report(first, "BROADCAST_OWNER", recordedId, "회원을 신고");

        String html = adminPage();

        assertThat(html).contains("목록에 보일 댓글 본문", "혐오·괴롭힘", "먼저 한 신고", "나중에 한 신고",
                "/broadcasts/" + recordedId, "목록방송자", "회원을 신고");
        // 같은 대상에 신고가 2건이라는 것을 알려 준다
        assertThat(open("먼저 한 신고").sameTargetCount()).isEqualTo(2);
        assertThat(html).contains("같은 대상 신고 2건");
        // 최신순: 나중에 한 신고가 먼저 나온다
        assertThat(html.indexOf("나중에 한 신고")).isLessThan(html.indexOf("먼저 한 신고"));
        // 운영자는 누가 신고했는지 본다(신고당한 사람에게만 감춘다)
        assertThat(html).contains("첫신고자", "둘째신고자");
    }

    // ---------- 처리 ----------

    @Test
    void 댓글_신고를_콘텐츠_삭제로_처리하면_댓글이_지워지고_같은_대상의_신고가_함께_닫힌다() throws Exception {
        MockHttpSession owner = MemberSessions.signUpAs(mvc, "댓글삭제방송자");
        MockHttpSession writer = MemberSessions.signUpAs(mvc, "나쁜댓글쓴이");
        MockHttpSession other = MemberSessions.signUpAs(mvc, "또다른신고자");
        Long recordedId = recordedBy(owner, "댓글 삭제 방송");
        Long badComment = commentOn(recordedId, writer, "지워질 댓글");
        Long goodComment = commentOn(recordedId, writer, "남을 댓글");
        Long reportA = report(owner, "COMMENT", badComment, "댓글 삭제 신고 A");
        Long reportB = report(other, "COMMENT", badComment, "댓글 삭제 신고 B");
        Long unrelated = report(other, "COMMENT", goodComment, "다른 댓글 신고");

        mvc.perform(post("/admin/reports/" + reportA + "/delete-content").session(admin))
                .andExpect(redirectedUrl("/admin/reports"));

        assertThat(commentBodies(recordedId)).containsExactly("남을 댓글");
        assertThat(isOpen(reportA)).isFalse();
        assertThat(isOpen(reportB)).isFalse();
        assertThat(isOpen(unrelated)).isTrue();
    }

    @Test
    void 녹화방송_신고를_콘텐츠_삭제로_처리하면_방송과_그_댓글이_지워진다() throws Exception {
        MockHttpSession owner = MemberSessions.signUpAs(mvc, "방송삭제방송자");
        MockHttpSession reporter = MemberSessions.signUpAs(mvc, "방송삭제신고자");
        Long recordedId = recordedBy(owner, "지워질 방송");
        commentOn(recordedId, reporter, "방송과 함께 지워질 댓글");
        Long reportId = report(reporter, "RECORDED", recordedId, "방송 삭제 신고");

        mvc.perform(post("/admin/reports/" + reportId + "/delete-content").session(admin))
                .andExpect(redirectedUrl("/admin/reports"));

        mvc.perform(get("/broadcasts/" + recordedId)).andExpect(status().isNotFound());
        // 방송 → 댓글 정리는 방송 삭제 이벤트로 흐른다(방송 모듈은 댓글을 모른다)
        assertThat(commentBodies(recordedId)).isEmpty();
        assertThat(isOpen(reportId)).isFalse();
    }

    @Test
    void 방송_중인_라이브_신고를_콘텐츠_삭제로_처리하면_종료한_뒤_지운다() throws Exception {
        MockHttpSession owner = MemberSessions.signUpAs(mvc, "라이브삭제방송자");
        MockHttpSession reporter = MemberSessions.signUpAs(mvc, "라이브삭제신고자");
        Long liveId = liveBy(owner, "지워질 라이브");
        Long reportId = report(reporter, "LIVE", liveId, "라이브 삭제 신고");
        assertThat(lives.find(liveId)).hasValueSatisfying(live -> assertThat(live.isOnAir()).isTrue());

        mvc.perform(post("/admin/reports/" + reportId + "/delete-content").session(admin))
                .andExpect(redirectedUrl("/admin/reports"));

        assertThat(lives.find(liveId)).isEmpty();
        assertThat(isOpen(reportId)).isFalse();
        // 그 회원은 다시 방송을 시작할 수 있다(방송 중인 라이브가 남아 있지 않다)
        liveBy(owner, "다시 시작한 라이브");
    }

    @Test
    void 문제_없음으로_처리하면_콘텐츠는_그대로이고_같은_대상의_신고만_닫힌다() throws Exception {
        MockHttpSession owner = MemberSessions.signUpAs(mvc, "문제없는방송자");
        MockHttpSession a = MemberSessions.signUpAs(mvc, "오해한신고자");
        MockHttpSession b = MemberSessions.signUpAs(mvc, "또오해한신고자");
        Long recordedId = recordedBy(owner, "문제 없는 방송");
        Long reportA = report(a, "RECORDED", recordedId, "문제 없음 신고 A");
        Long reportB = report(b, "RECORDED", recordedId, "문제 없음 신고 B");

        mvc.perform(post("/admin/reports/" + reportA + "/dismiss").session(admin)).andExpect(redirectedUrl("/admin/reports"));

        mvc.perform(get("/broadcasts/" + recordedId)).andExpect(status().isOk());
        assertThat(isOpen(reportA)).isFalse();
        assertThat(isOpen(reportB)).isFalse();
        assertThat(adminPage()).doesNotContain("문제 없음 신고 A", "문제 없음 신고 B");
    }

    @Test
    void 회원_신고에는_지울_콘텐츠가_없어_콘텐츠_삭제를_받지_않는다() throws Exception {
        MockHttpSession owner = MemberSessions.signUpAs(mvc, "회원신고대상");
        MockHttpSession reporter = MemberSessions.signUpAs(mvc, "회원신고자");
        Long recordedId = recordedBy(owner, "회원 신고 방송");
        Long reportId = report(reporter, "BROADCAST_OWNER", recordedId, "회원 신고 삭제 시도");

        mvc.perform(post("/admin/reports/" + reportId + "/delete-content").session(admin)).andExpect(status().isBadRequest());

        assertThat(isOpen(reportId)).isTrue();
        mvc.perform(get("/broadcasts/" + recordedId)).andExpect(status().isOk());
    }

    @Test
    void 대상이_이미_지워진_신고는_이미_삭제됨으로_보이고_닫을_수_있다() throws Exception {
        MockHttpSession owner = MemberSessions.signUpAs(mvc, "스스로지운이");
        MockHttpSession reporter = MemberSessions.signUpAs(mvc, "늦은신고자");
        Long recordedId = recordedBy(owner, "댓글이 지워질 방송");
        Long commentId = commentOn(recordedId, owner, "작성자가 스스로 지울 댓글");
        Long reportId = report(reporter, "COMMENT", commentId, "이미 지워진 대상 신고");
        // 운영자가 보기 전에 작성자가 스스로 지운다
        mvc.perform(post("/comments/" + commentId + "/delete").session(owner)).andExpect(status().is3xxRedirection());

        assertThat(open("이미 지워진 대상 신고").gone()).isTrue();
        String html = adminPage();
        assertThat(html).contains("이미 지워진 대상 신고", "이미 삭제됨").doesNotContain("작성자가 스스로 지울 댓글");

        // 지울 것이 없어도 콘텐츠 삭제를 눌러 닫을 수 있다(오류가 아니다)
        mvc.perform(post("/admin/reports/" + reportId + "/delete-content").session(admin))
                .andExpect(redirectedUrl("/admin/reports"));
        assertThat(isOpen(reportId)).isFalse();
    }

    @Test
    void 방송을_지운_뒤_남은_댓글_신고는_이미_삭제됨으로_보이고_한_번에_닫을_수_있다() throws Exception {
        MockHttpSession owner = MemberSessions.signUpAs(mvc, "한번에방송자");
        MockHttpSession writer = MemberSessions.signUpAs(mvc, "한번에댓글쓴이");
        MockHttpSession reporter = MemberSessions.signUpAs(mvc, "한번에신고자");
        Long recordedId = recordedBy(owner, "한 번에 닫을 방송");
        Long keptRecordedId = recordedBy(owner, "남아 있는 방송");
        Long broadcastReport = report(reporter, "RECORDED", recordedId, "한 번에: 방송 신고");
        Long commentReportA = report(reporter, "COMMENT", commentOn(recordedId, writer, "한번에 댓글 A"), "한 번에: 댓글 신고 A");
        Long commentReportB = report(reporter, "COMMENT", commentOn(recordedId, writer, "한번에 댓글 B"), "한 번에: 댓글 신고 B");
        Long keptReport = report(reporter, "RECORDED", keptRecordedId, "한 번에: 남을 신고");

        // 방송을 지우면 방송 신고만 닫히고, 함께 지워진 댓글의 신고 두 건은 "이미 삭제됨"으로 남는다
        mvc.perform(post("/admin/reports/" + broadcastReport + "/delete-content").session(admin))
                .andExpect(redirectedUrl("/admin/reports"));
        assertThat(open("한 번에: 댓글 신고 A").gone()).isTrue();
        assertThat(open("한 번에: 댓글 신고 B").gone()).isTrue();
        assertThat(adminPage()).contains("이미 삭제된 신고 모두 닫기");

        // 운영자가 아니면 닫을 수 없다
        mvc.perform(post("/admin/reports/close-gone").session(sameNumberOnly)).andExpect(status().isForbidden());
        assertThat(isOpen(commentReportA)).isTrue();

        mvc.perform(post("/admin/reports/close-gone").session(admin)).andExpect(redirectedUrl("/admin/reports"));

        assertThat(isOpen(commentReportA)).isFalse();
        assertThat(isOpen(commentReportB)).isFalse();
        // 대상이 남아 있는 신고는 건드리지 않는다
        assertThat(isOpen(keptReport)).isTrue();
    }

    @Test
    void 없는_신고나_이미_처리한_신고를_다시_처리하면_404다() throws Exception {
        MockHttpSession owner = MemberSessions.signUpAs(mvc, "두번처리방송자");
        MockHttpSession reporter = MemberSessions.signUpAs(mvc, "두번처리신고자");
        Long reportId = report(reporter, "RECORDED", recordedBy(owner, "두 번 처리 방송"), "두 번 처리 신고");
        mvc.perform(post("/admin/reports/" + reportId + "/dismiss").session(admin)).andExpect(status().is3xxRedirection());

        mvc.perform(post("/admin/reports/" + reportId + "/dismiss").session(admin)).andExpect(status().isNotFound());
        mvc.perform(post("/admin/reports/999999/delete-content").session(admin)).andExpect(status().isNotFound());
    }

    // ---------- 머리글 ----------

    @Test
    void 운영자의_머리글에는_처리_안_된_신고_수가_보이고_다른_회원에게는_보이지_않는다() throws Exception {
        MockHttpSession owner = MemberSessions.signUpAs(mvc, "머리글방송자");
        MockHttpSession member = MemberSessions.signUpAs(mvc, "머리글회원");
        report(member, "RECORDED", recordedBy(owner, "머리글 방송"), "머리글 신고");
        long count = reports.openCount();

        String asAdmin = mvc.perform(get("/broadcasts").session(admin)).andReturn().getResponse().getContentAsString();
        assertThat(asAdmin).contains("href=\"/admin/reports\"").containsPattern("신고\\s*<span[^>]*>" + count + "</span>");

        for (MockHttpSession notAdmin : new MockHttpSession[] {member, sameNumberOnly, sameLoginIdOnly, null}) {
            String html = mvc.perform(notAdmin == null ? get("/broadcasts") : get("/broadcasts").session(notAdmin))
                    .andReturn().getResponse().getContentAsString();
            assertThat(html).doesNotContain("/admin/reports");
        }
    }
}
