package kr.devcourse.chzzk;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import kr.devcourse.chzzk.comment.BroadcastKind;
import kr.devcourse.chzzk.comment.CommentService;
import kr.devcourse.chzzk.member.MemberService;
import kr.devcourse.chzzk.moderation.BlockService;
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
 * 회원 차단(SPEC-ugc-moderation.md 가정 2·3·10) 웹 테스트. 실제 보안 필터 체인을 거친다.
 * 이름 규칙: A 가 차단하는 사람, B 가 차단당하는 사람, C 는 상관없는 사람이다. 탈퇴와의 관계도 보므로 탈퇴 기능을 켠다.
 */
@SpringBootTest(properties = "chzzk.account.deletion-enabled=true")
class BlockWebTest {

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
    MemberService members;
    @Autowired
    BlockService blocks;

    MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = TestWeb.mvc(context);
    }

    /** 아이디를 정해 가입한다(회원 번호를 찾아야 하는 테스트용). */
    MockHttpSession signUp(String loginId, String nickname) throws Exception {
        return (MockHttpSession) mvc.perform(post("/signup").param("loginId", loginId).param("password", PASSWORD)
                        .param("nickname", nickname).param("agreeTerms", "true"))
                .andExpect(status().is3xxRedirection())
                .andReturn().getRequest().getSession(false);
    }

    Long memberId(String loginId) {
        return members.findByLoginId(loginId).orElseThrow().getId();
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

    MockHttpServletRequestBuilder block(MockHttpSession blocker, String type, Long id) {
        return post("/blocks").session(blocker).param("type", type).param("id", String.valueOf(id));
    }

    String page(MockHttpSession session, String url) throws Exception {
        MockHttpServletRequestBuilder request = session == null ? get(url) : get(url).session(session);
        return mvc.perform(request).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    /** 내 정보 화면의 해제 폼에서 차단 행 번호를 읽는다(화면에 보이는 것만으로 해제할 수 있어야 한다). */
    Long blockIdOnAccountPage(MockHttpSession session) throws Exception {
        Matcher form = Pattern.compile("action=\"/blocks/(\\d+)/delete\"").matcher(page(session, "/account"));
        assertThat(form.find()).as("내 정보 화면에 해제 폼이 있다").isTrue();
        return Long.valueOf(form.group(1));
    }

    // ---------- 차단하기 ----------

    @Test
    void 비로그인으로_차단_화면을_열거나_차단하거나_해제하면_로그인_화면으로_간다() throws Exception {
        mvc.perform(get("/blocks/new").param("type", "COMMENT_AUTHOR").param("id", "1")).andExpect(redirectedUrl("/login"));
        mvc.perform(post("/blocks").param("type", "COMMENT_AUTHOR").param("id", "1")).andExpect(redirectedUrl("/login"));
        mvc.perform(post("/blocks/1/delete")).andExpect(redirectedUrl("/login"));
    }

    @Test
    void 남의_댓글과_방송_화면에_차단_링크가_있고_내_것에는_없다() throws Exception {
        MockHttpSession a = MemberSessions.signUpAs(mvc, "링크보는A");
        MockHttpSession b = MemberSessions.signUpAs(mvc, "링크의B");
        Long recordedId = recordedBy(b, "링크 확인 방송");
        Long commentId = commentOn(recordedId, b, "링크 확인 댓글");

        String asA = page(a, "/broadcasts/" + recordedId);
        // 회원 번호가 아니라 댓글·방송 번호로 차단한다
        assertThat(asA).contains("/blocks/new?type=COMMENT_AUTHOR&amp;id=" + commentId,
                "/blocks/new?type=BROADCAST_OWNER&amp;id=" + recordedId);
        assertThat(page(b, "/broadcasts/" + recordedId)).doesNotContain("/blocks/new");
    }

    @Test
    void 차단_확인_화면은_누구를_차단하는지와_효과를_보여_주고_열기만_해서는_차단되지_않는다() throws Exception {
        MockHttpSession a = signUp("confirma1", "확인하는A");
        MockHttpSession b = signUp("confirmb1", "확인당할B");
        Long recordedId = recordedBy(b, "확인 화면 방송");

        String html = mvc.perform(get("/blocks/new").session(a).param("type", "BROADCAST_OWNER").param("id", recordedId.toString()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();

        assertThat(html).contains("확인당할B", "댓글이 내 화면에 보이지 않습니다", "내 방송에 댓글을 쓸 수 없습니다");
        assertThat(blocks.blockedBy(memberId("confirma1"))).isEmpty();
    }

    @Test
    void 차단하면_차단한_사람_화면에서만_그_회원의_댓글이_안_보인다() throws Exception {
        MockHttpSession a = MemberSessions.signUpAs(mvc, "댓글차단A");
        MockHttpSession b = MemberSessions.signUpAs(mvc, "댓글차단B");
        MockHttpSession c = MemberSessions.signUpAs(mvc, "댓글구경C");
        Long recordedId = recordedBy(c, "댓글 차단 방송");
        Long commentId = commentOn(recordedId, b, "B가 쓴 보기 싫은 댓글");
        commentOn(recordedId, c, "C가 쓴 댓글");

        mvc.perform(block(a, "COMMENT_AUTHOR", commentId))
                .andExpect(redirectedUrl("/broadcasts/" + recordedId + "?blocked"));

        // A 의 화면(HTML)과 JSON(라이브 화면이 읽는 목록) 모두에서 B 의 댓글만 빠진다
        assertThat(page(a, "/broadcasts/" + recordedId)).doesNotContain("B가 쓴 보기 싫은 댓글").contains("C가 쓴 댓글");
        assertThat(page(a, "/broadcasts/" + recordedId + "/comments")).doesNotContain("B가 쓴 보기 싫은 댓글").contains("C가 쓴 댓글");
        // 다른 회원, 비로그인, B 본인에게는 그대로 보인다(데이터는 지우지 않는다)
        assertThat(page(c, "/broadcasts/" + recordedId)).contains("B가 쓴 보기 싫은 댓글");
        assertThat(page(null, "/broadcasts/" + recordedId)).contains("B가 쓴 보기 싫은 댓글");
        assertThat(page(b, "/broadcasts/" + recordedId)).contains("B가 쓴 보기 싫은 댓글");
        // 돌아온 화면에 안내가 보인다
        assertThat(page(a, "/broadcasts/" + recordedId + "?blocked")).contains("차단했습니다");
    }

    @Test
    void 차단하면_차단한_사람의_웹_방송_목록에서만_그_회원의_녹화방송과_라이브가_안_보인다() throws Exception {
        MockHttpSession a = MemberSessions.signUpAs(mvc, "목록차단A");
        MockHttpSession b = MemberSessions.signUpAs(mvc, "목록차단B");
        MockHttpSession c = MemberSessions.signUpAs(mvc, "목록구경C");
        Long recordedId = recordedBy(b, "B의 가려질 녹화방송");
        Long liveId = liveBy(b, "B의 가려질 라이브");
        recordedBy(c, "C의 보이는 녹화방송");
        assertThat(page(a, "/broadcasts")).contains("B의 가려질 녹화방송", "B의 가려질 라이브");

        mvc.perform(block(a, "LIVE_OWNER", liveId)).andExpect(redirectedUrl("/live/" + liveId + "?blocked"));

        assertThat(page(a, "/broadcasts")).doesNotContain("B의 가려질 녹화방송", "B의 가려질 라이브").contains("C의 보이는 녹화방송");
        assertThat(page(c, "/broadcasts")).contains("B의 가려질 녹화방송", "B의 가려질 라이브");
        assertThat(page(null, "/broadcasts")).contains("B의 가려질 녹화방송", "B의 가려질 라이브");
        // 목록에서만 가린다: 주소를 아는 방송 화면은 그대로 열린다(스펙의 범위)
        mvc.perform(get("/broadcasts/" + recordedId).session(a)).andExpect(status().isOk());
    }

    @Test
    void 차단당한_회원은_차단한_사람의_방송에_댓글을_쓸_수_없고_다른_방송에는_쓸_수_있다() throws Exception {
        MockHttpSession a = MemberSessions.signUpAs(mvc, "쓰기차단A");
        MockHttpSession b = MemberSessions.signUpAs(mvc, "쓰기차단B");
        MockHttpSession c = MemberSessions.signUpAs(mvc, "쓰기구경C");
        Long recordedOfA = recordedBy(a, "A의 녹화방송");
        Long liveOfA = liveBy(a, "A의 라이브");
        Long recordedOfC = recordedBy(c, "C의 녹화방송");
        Long commentId = commentOn(recordedOfA, b, "차단 전에 쓴 댓글");
        mvc.perform(block(a, "COMMENT_AUTHOR", commentId)).andExpect(status().is3xxRedirection());

        mvc.perform(post("/broadcasts/" + recordedOfA + "/comments").session(b).param("body", "차단 뒤 녹화방송 댓글"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/live/" + liveOfA + "/comments").session(b).param("body", "차단 뒤 라이브 댓글"))
                .andExpect(status().isBadRequest());

        assertThat(comments.list(BroadcastKind.RECORDED, recordedOfA, null)).extracting(CommentService.CommentView::body)
                .doesNotContain("차단 뒤 녹화방송 댓글");
        assertThat(comments.list(BroadcastKind.LIVE, liveOfA, null)).isEmpty();
        // 남의 방송에는 쓸 수 있고, 상관없는 회원은 A 의 방송에 쓸 수 있다
        commentOn(recordedOfC, b, "다른 방송에 쓴 댓글");
        commentOn(recordedOfA, c, "C가 A의 방송에 쓴 댓글");
    }

    @Test
    void 차단당한_회원은_차단_전에_쓴_댓글을_고칠_수_없지만_지울_수는_있다() throws Exception {
        MockHttpSession a = MemberSessions.signUpAs(mvc, "수정차단A");
        MockHttpSession b = MemberSessions.signUpAs(mvc, "수정차단B");
        Long recordedOfA = recordedBy(a, "수정 차단: A의 방송");
        Long commentId = commentOn(recordedOfA, b, "차단 전에 쓴 원래 댓글");
        mvc.perform(block(a, "COMMENT_AUTHOR", commentId)).andExpect(status().is3xxRedirection());

        // 수정도 쓰기다: 고친 내용은 A 에게는 안 보여도 다른 시청자에게 보인다
        mvc.perform(post("/comments/" + commentId + "/edit").session(b).param("body", "차단 뒤에 고친 내용"))
                .andExpect(status().isBadRequest());
        assertThat(comments.list(BroadcastKind.RECORDED, recordedOfA, null)).extracting(CommentService.CommentView::body)
                .containsExactly("차단 전에 쓴 원래 댓글");

        // 자기 글을 거두는 것은 막지 않는다
        mvc.perform(post("/comments/" + commentId + "/delete").session(b)).andExpect(status().is3xxRedirection());
        assertThat(comments.list(BroadcastKind.RECORDED, recordedOfA, null)).isEmpty();
    }

    @Test
    void 같은_회원을_두_번_차단해도_차단은_한_건이다() throws Exception {
        MockHttpSession a = signUp("twicea1", "두번차단A");
        MockHttpSession b = signUp("twiceb1", "두번차단B");
        Long recordedId = recordedBy(b, "두 번 차단 방송");
        Long commentId = commentOn(recordedId, b, "두 번 차단 댓글");

        mvc.perform(block(a, "BROADCAST_OWNER", recordedId)).andExpect(status().is3xxRedirection());
        // 다른 길(댓글)로 같은 회원을 또 차단해도 오류가 아니다
        mvc.perform(block(a, "COMMENT_AUTHOR", commentId)).andExpect(status().is3xxRedirection());

        assertThat(blocks.blocksOf(memberId("twicea1"))).hasSize(1);
    }

    @Test
    void 나_자신이나_없는_대상이나_콘텐츠_종류는_차단할_수_없다() throws Exception {
        MockHttpSession a = signUp("selfa1", "자기차단A");
        Long ownRecordedId = recordedBy(a, "내 방송");

        mvc.perform(get("/blocks/new").session(a).param("type", "BROADCAST_OWNER").param("id", ownRecordedId.toString()))
                .andExpect(status().isBadRequest());
        mvc.perform(block(a, "BROADCAST_OWNER", ownRecordedId)).andExpect(status().isBadRequest());
        mvc.perform(block(a, "COMMENT_AUTHOR", 987_654L)).andExpect(status().isNotFound());
        // 주소를 고쳐 콘텐츠 신고용 종류를 보낸 경우
        mvc.perform(block(a, "RECORDED", ownRecordedId)).andExpect(status().isBadRequest());

        assertThat(blocks.blocksOf(memberId("selfa1"))).isEmpty();
    }

    // ---------- 차단한 회원 목록과 해제 ----------

    @Test
    void 내_정보에서_차단한_회원을_보고_해제하면_댓글과_방송이_다시_보이고_그_회원이_다시_댓글을_쓸_수_있다() throws Exception {
        MockHttpSession a = MemberSessions.signUpAs(mvc, "해제하는A");
        MockHttpSession b = MemberSessions.signUpAs(mvc, "해제될B");
        Long recordedOfA = recordedBy(a, "해제 확인: A의 방송");
        recordedBy(b, "해제 확인: B의 방송");
        Long commentId = commentOn(recordedOfA, b, "해제되면 다시 보일 댓글");
        assertThat(page(a, "/account")).contains("차단한 회원이 없습니다");
        mvc.perform(block(a, "COMMENT_AUTHOR", commentId)).andExpect(status().is3xxRedirection());
        assertThat(page(a, "/account")).contains("해제될B");
        assertThat(page(a, "/broadcasts")).doesNotContain("해제 확인: B의 방송");

        mvc.perform(post("/blocks/" + blockIdOnAccountPage(a) + "/delete").session(a))
                .andExpect(redirectedUrl("/account?unblocked"));

        assertThat(page(a, "/account")).doesNotContain("해제될B").contains("차단한 회원이 없습니다");
        assertThat(page(a, "/account?unblocked")).contains("차단을 해제했습니다");
        assertThat(page(a, "/broadcasts/" + recordedOfA)).contains("해제되면 다시 보일 댓글");
        assertThat(page(a, "/broadcasts")).contains("해제 확인: B의 방송");
        commentOn(recordedOfA, b, "해제 뒤에 쓴 댓글");
    }

    @Test
    void 남의_차단_행_번호나_없는_번호로_해제하면_404이고_차단은_그대로다() throws Exception {
        MockHttpSession a = signUp("ownera1", "차단주인A");
        MockHttpSession b = signUp("ownerb1", "차단당한B");
        MockHttpSession stranger = MemberSessions.signUpAs(mvc, "남의차단푸는이");
        mvc.perform(block(a, "BROADCAST_OWNER", recordedBy(b, "남의 차단 방송"))).andExpect(status().is3xxRedirection());
        Long blockId = blockIdOnAccountPage(a);

        // 행 번호는 차례로 늘어나 추측할 수 있다: 번호만 맞혀서는 남의 차단을 풀 수 없다
        mvc.perform(post("/blocks/" + blockId + "/delete").session(stranger)).andExpect(status().isNotFound());
        // 차단당한 본인도 풀 수 없다
        mvc.perform(post("/blocks/" + blockId + "/delete").session(b)).andExpect(status().isNotFound());
        mvc.perform(post("/blocks/987654/delete").session(a)).andExpect(status().isNotFound());

        assertThat(blocks.blockedBy(memberId("ownera1"))).containsExactly(memberId("ownerb1"));
    }

    // ---------- 탈퇴와의 관계 ----------

    @Test
    void 탈퇴하면_그_회원이_한_차단과_그_회원을_향한_차단이_모두_지워진다() throws Exception {
        MockHttpSession leaver = signUp("leaver01", "탈퇴하는이");
        MockHttpSession blockedByLeaver = signUp("leaver02", "탈퇴자가차단한이");
        MockHttpSession blocksLeaver = signUp("leaver03", "탈퇴자를차단한이");
        MockHttpSession unrelated = signUp("leaver04", "상관없는이");
        mvc.perform(block(leaver, "BROADCAST_OWNER", recordedBy(blockedByLeaver, "탈퇴자가 차단한 방송")))
                .andExpect(status().is3xxRedirection());
        mvc.perform(block(blocksLeaver, "BROADCAST_OWNER", recordedBy(leaver, "탈퇴자의 방송"))).andExpect(status().is3xxRedirection());
        // 상관없는 차단은 남아야 한다
        mvc.perform(block(unrelated, "BROADCAST_OWNER", recordedBy(blockedByLeaver, "남을 차단의 방송")))
                .andExpect(status().is3xxRedirection());
        Long leaverId = memberId("leaver01");

        mvc.perform(post("/account/delete").session(leaver).param("password", PASSWORD)).andExpect(status().is3xxRedirection());

        assertThat(blocks.blocksOf(leaverId)).isEmpty();
        assertThat(blocks.blockedBy(memberId("leaver03"))).isEmpty();
        assertThat(page(blocksLeaver, "/account")).contains("차단한 회원이 없습니다");
        assertThat(blocks.blockedBy(memberId("leaver04"))).containsExactly(memberId("leaver02"));
    }

    // ---------- 회원 번호를 내보내지 않는다 ----------

    @Test
    void 차단_화면과_차단한_회원_목록에_회원_번호를_담은_입력이_없다() throws Exception {
        MockHttpSession a = MemberSessions.signUpAs(mvc, "번호확인A");
        MockHttpSession b = MemberSessions.signUpAs(mvc, "번호확인B");
        Long recordedId = recordedBy(b, "번호 확인 방송");

        String confirm = mvc.perform(get("/blocks/new").session(a).param("type", "BROADCAST_OWNER").param("id", recordedId.toString()))
                .andReturn().getResponse().getContentAsString();
        mvc.perform(block(a, "BROADCAST_OWNER", recordedId)).andExpect(status().is3xxRedirection());
        String account = page(a, "/account");

        // 폼이 보내는 것은 종류와 방송 번호, 그리고 차단 행 번호뿐이다
        List<String> names = Pattern.compile("name=\"([^\"]+)\"").matcher(confirm + account).results()
                .map(match -> match.group(1)).distinct().toList();
        assertThat(names).doesNotContain("memberId", "blockedId", "blockerId");
        assertThat(confirm).contains("name=\"type\"", "name=\"id\"");
    }
}
