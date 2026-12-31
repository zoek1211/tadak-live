package kr.devcourse.chzzk;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.util.concurrent.atomic.AtomicInteger;
import javax.sql.DataSource;
import kr.devcourse.chzzk.broadcast.RecordedBroadcastService;
import kr.devcourse.chzzk.live.LiveBroadcastService;
import kr.devcourse.chzzk.member.MemberService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.ResultMatcher;
import org.springframework.web.context.WebApplicationContext;

/**
 * 회원 행의 잠금을 기다리다 시간 초과됐을 때의 응답(#179): 회원 행을 잠그는 모든 요청이 500 대신 503 과 다시 시도하라는 안내로 답하고,
 * 아무것도 바꾸지 않는다. 몇 초를 기다리는지는 DB 마다 달라 여기서 보지 않는다(Postgres 는 {@link ClusterMemberLockTimeoutTest}).
 */
@SpringBootTest(properties = {
        // 운영자는 이 클래스의 빈 DB 에 가장 먼저 가입하는 회원이다(AdminReportWebTest 와 같은 방식)
        "chzzk.moderation.admins=1:adminone",
        "chzzk.account.deletion-enabled=true"})
class MemberLockTimeoutWebTest {

    private static final String MESSAGE = "잠시 뒤 다시 시도해 주세요.";
    private static final AtomicInteger SEQ = new AtomicInteger();

    @TempDir
    static Path dataDir;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("chzzk.data-dir", dataDir::toString);
        // H2 의 기본 한도 2초를 줄여 테스트마다 2초씩 기다리지 않게 한다
        registry.add("spring.datasource.url", () -> "jdbc:h2:file:" + dataDir + "/chzzk;LOCK_TIMEOUT=200");
    }

    @Autowired
    WebApplicationContext context;
    @Autowired
    DataSource dataSource;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    MemberService members;
    @Autowired
    LiveBroadcastService lives;
    @Autowired
    RecordedBroadcastService recordedBroadcasts;

    /** 클래스에서 한 번만 가입한다: 가입 순서가 회원 번호(1)를 정한다. */
    static MockHttpSession admin;

    MockMvc mvc;
    MockHttpSession session;
    String loginId;
    Long memberId;

    @BeforeEach
    void setUp() throws Exception {
        mvc = TestWeb.mvc(context);
        if (admin == null) {
            admin = AccountDeletionWebTest.signUp(mvc, "adminone", "운영자");
            assertThat(members.findByLoginId("adminone").orElseThrow().getId()).isEqualTo(1L);
        }
        loginId = "locked" + SEQ.incrementAndGet() + "x";
        session = AccountDeletionWebTest.signUp(mvc, loginId, "잠긴회원");
        memberId = members.findByLoginId(loginId).orElseThrow().getId();
    }

    @Test
    void 라이브_시작은_503_JSON_으로_답하고_잠금이_풀리면_다시_시작할_수_있다() throws Exception {
        RequestBuilder start = post("/live").session(session).contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"라이브\"}");

        whileMemberLocked(start).andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.error", containsString(MESSAGE)));

        assertThat(lives.list()).noneMatch(live -> live.isOwnedBy(memberId));
        mvc.perform(start).andExpect(status().isOk());
    }

    @Test
    void 녹화방송_등록은_입력값을_채운_등록_화면에_503_으로_알리고_올린_파일을_남기지_않는다() throws Exception {
        whileMemberLocked(multipart("/broadcasts")
                .file(new MockMultipartFile("videoFile", "locked.mp4", "video/mp4", new byte[] {1, 2, 3}))
                .param("title", "잠긴 사이 올린 방송").session(session))
                .andExpect(status().isServiceUnavailable())
                .andExpect(content().string(containsString(MESSAGE)))
                .andExpect(content().string(containsString("value=\"잠긴 사이 올린 방송\"")))
                .andExpect(memberHeader("잠긴회원"));

        assertThat(recordedBroadcasts.list()).noneMatch(broadcast -> broadcast.isOwnedBy(memberId));
        try (var files = Files.walk(dataDir)) {
            assertThat(files.filter(file -> file.toString().endsWith(".mp4"))).as("시간 초과된 등록의 영상 파일").isEmpty();
        }
    }

    @Test
    void 회원_탈퇴는_탈퇴_화면에_503_으로_알리고_비밀번호를_틀린_것으로_세지_않는다() throws Exception {
        whileMemberLocked(post("/account/delete").session(session).param("password", AccountDeletionWebTest.PASSWORD))
                .andExpect(status().isServiceUnavailable())
                .andExpect(content().string(containsString(MESSAGE)));

        assertThat(members.findById(memberId).orElseThrow().isDeleted()).isFalse();
        // 다음에 처음 틀렸을 때 남은 횟수가 4번이면 앞의 시간 초과는 세지 않은 것이다
        mvc.perform(post("/account/delete").session(session).param("password", "wrong-password"))
                .andExpect(status().isBadRequest())
                .andExpect(content().string(containsString("4번 더 틀리면")));
    }

    @Test
    void 이용_정지는_신고_처리_화면에_503_으로_알리고_신고를_열어_둔다() throws Exception {
        // 신고 화면을 거치면 방송까지 만들어야 해서 신고 한 줄만 직접 넣는다
        jdbc.update("insert into report (reporter_id, target_type, target_id, reason, created_at, status)"
                + " values (1, 'MEMBER', ?, 'HATE', current_timestamp, 'OPEN')", memberId);
        Long reportId = jdbc.queryForObject("select id from report where target_id = ?", Long.class, memberId);

        whileMemberLocked(post("/admin/reports/" + reportId + "/suspend-member").session(admin))
                .andExpect(status().isServiceUnavailable())
                .andExpect(content().string(containsString(MESSAGE)))
                .andExpect(content().string(containsString("/admin/reports/" + reportId + "/suspend-member")))
                .andExpect(memberHeader("운영자"))
                .andExpect(openReportBadge());

        assertThat(members.findById(memberId).orElseThrow().isSuspended()).isFalse();
    }

    @Test
    void 대리_탈퇴는_신고_처리_화면에_503_으로_알리고_탈퇴시키지_않는다() throws Exception {
        members.suspend(memberId);
        RequestBuilder delete = post("/admin/members/delete").session(admin).param("loginId", loginId).param("confirm", "true");

        whileMemberLocked(delete).andExpect(status().isServiceUnavailable())
                .andExpect(content().string(containsString(MESSAGE)))
                .andExpect(memberHeader("운영자"))
                .andExpect(openReportBadge());

        assertThat(members.findById(memberId).orElseThrow().isDeleted()).isFalse();
        mvc.perform(delete).andExpect(redirectedUrl("/admin/reports?memberDeleted"));
    }

    @Test
    void 잠긴_동안에도_화면은_열린다() throws Exception {
        whileMemberLocked(get("/account").session(session)).andExpect(status().isOk());
    }

    /** 오류 안내 화면이라도 비로그인이면 머리글은 그대로 로그인·회원가입이다. 가입 거절도 {@code @ExceptionHandler} 가 그린다. */
    @Test
    void 비로그인_오류_화면의_머리글은_로그인과_회원가입을_보인다() throws Exception {
        mvc.perform(post("/signup").param("loginId", "x").param("password", "x").param("nickname", ""))
                .andExpect(status().isBadRequest())
                .andExpect(content().string(containsString("class=\"button button-ghost\" href=\"/login\"")))
                .andExpect(content().string(not(containsString("class=\"member-name\""))))
                .andExpect(content().string(not(containsString("href=\"/admin/reports\""))));
    }

    /** 머리글이 이 회원으로 로그인한 모습인가(#190). */
    private static ResultMatcher memberHeader(String nickname) {
        return result -> assertThat(result.getResponse().getContentAsString())
                .contains("class=\"member-name\" href=\"/account\">" + nickname + "<")
                .doesNotContain("class=\"button button-ghost\" href=\"/login\"");
    }

    /** 머리글이 운영자에게 지금 열린 신고 수를 보이는가(#190). */
    private ResultMatcher openReportBadge() {
        return result -> {
            Long open = jdbc.queryForObject("select count(*) from report where status = 'OPEN'", Long.class);
            assertThat(result.getResponse().getContentAsString())
                    .containsPattern("href=\"/admin/reports\">신고 <span class=\"badge[^\"]*\">" + open + "<");
        };
    }

    /** 다른 연결이 회원 행을 잠근 채로 요청을 보낸다. 요청이 끝난 뒤에 잠금을 푼다. */
    private ResultActions whileMemberLocked(RequestBuilder request) throws Exception {
        try (Connection holder = dataSource.getConnection()) {
            holder.setAutoCommit(false);
            try (var lock = holder.prepareStatement("select id from member where id = ? for update")) {
                lock.setLong(1, memberId);
                lock.executeQuery();
                return mvc.perform(request);
            } finally {
                holder.rollback();
            }
        }
    }
}
