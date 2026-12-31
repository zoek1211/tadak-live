package kr.devcourse.chzzk;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import kr.devcourse.chzzk.broadcast.RecordedBroadcastService;
import kr.devcourse.chzzk.member.AccountDeletionService;
import kr.devcourse.chzzk.member.MemberLockTimeoutException;
import kr.devcourse.chzzk.member.MemberService;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * 회원 행 잠금의 대기 한도 3초(#179)를 운영 DB 인 Postgres 에서 확인한다. H2 는 한도를 거는 방법도 기본값도 달라 증거가 되지 않는다.
 * 다른 연결이 행을 쥔 채 요청을 보내, 기다림이 끝나는 시각과 그 뒤 연결의 상태를 본다. Docker 가 없으면 건너뛴다.
 */
@Testcontainers(disabledWithoutDocker = true)
// 하이버네이트가 실제로 보낸 SQL 을 로그에서 읽으려고 출력을 붙잡는다
@ExtendWith(OutputCaptureExtension.class)
class ClusterMemberLockTimeoutTest {

    /** 3초 한도로 끝났다고 볼 범위. 위쪽은 느린 CI 를 위한 여유다. */
    private static final Duration AT_LEAST = Duration.ofMillis(2800);
    private static final Duration AT_MOST = Duration.ofSeconds(5);

    @TempDir
    Path dataDir;

    @Test
    void 회원_행이_잠겨_있으면_3초_뒤_503_으로_끝나고_연결은_한도_없이_풀로_돌아온다() throws Exception {
        try (var cluster = ClusterHarness.newCluster(dataDir)) {
            // 연결이 둘뿐이라, 하나가 행을 쥐고 있는 동안 쓸 수 있는 연결은 시간 초과를 겪은 바로 그 연결이다
            var a = cluster.start("A", "--spring.datasource.hikari.maximum-pool-size=2");
            TestLogin.Http member = a.member();
            Long memberId = onlyMemberId(a);

            try (Connection holder = lockRow(a, "member", memberId)) {
                Timed<HttpResponse<String>> late = timed(() -> member.startLive("늦은 라이브"));

                assertThat(late.result().statusCode()).isEqualTo(503);
                assertThat(late.result().body()).contains("잠시 뒤 다시 시도해 주세요.");
                assertThat(late.elapsed()).isBetween(AT_LEAST, AT_MOST);
                assertThat(lockTimeoutSetting(a)).as("풀에 돌아온 연결의 lock_timeout").isEqualTo("0");
                holder.rollback();
            }
            assertThat(member.startLive("다시 시작한 라이브").statusCode()).isEqualTo(200);
        }
    }

    @Test
    void 한도는_회원_행을_잠그는_쿼리_바로_앞에서_걸리고_바로_뒤에서_풀린다(CapturedOutput output) throws Exception {
        try (var cluster = ClusterHarness.newCluster(dataDir)) {
            var a = cluster.start("A", "--logging.level.org.hibernate.SQL=debug");

            assertThat(a.member().startLive("라이브").statusCode()).isEqualTo(200);

            // 되돌린 뒤에 나가는 "이미 방송 중" 확인과 저장에는 한도가 없다
            assertThat(output.getAll()).containsSubsequence("set local lock_timeout = 3000", "from member",
                    "for no key update", "set local lock_timeout = 0", "from live_broadcast", "insert into live_broadcast");
            assertThat(output.getAll()).containsOnlyOnce("set local lock_timeout = 3000");
        }
    }

    @Test
    void 회원_행을_잠근_뒤_같은_트랜잭션의_신고_행_잠금은_3초를_넘겨도_기다린다() throws Exception {
        try (var cluster = ClusterHarness.newCluster(dataDir)) {
            var a = cluster.start("A");
            TestLogin.Http admin = a.member();
            JdbcTemplate jdbc = a.context().getBean(JdbcTemplate.class);
            Long adminId = onlyMemberId(a);
            String adminLoginId = jdbc.queryForObject("select login_id from member", String.class);
            a.member();
            Long targetId = jdbc.queryForObject("select id from member where id <> ?", Long.class, adminId);
            jdbc.update("insert into report (reporter_id, target_type, target_id, reason, created_at, status)"
                    + " values (?, 'MEMBER', ?, 'HATE', now(), 'OPEN')", adminId, targetId);
            Long reportId = jdbc.queryForObject("select id from report", Long.class);
            // 운영자는 시작할 때 설정으로 정해지므로, 가입한 회원을 운영자로 둔 인스턴스를 하나 더 띄운다
            var b = cluster.start("B", "--chzzk.moderation.admins=" + adminId + ":" + adminLoginId);

            ExecutorService pool = Executors.newSingleThreadExecutor();
            try (Connection holder = lockRow(a, "report", reportId)) {
                // 이용 정지는 회원 행을 (한도와 함께) 잠근 뒤 신고 행을 잠근다. 신고 행을 회원 한도보다 오래 쥐고 있는다
                Future<Timed<HttpResponse<String>>> suspension = pool.submit(() -> timed(
                        () -> b.withSession(admin).post("/admin/reports/" + reportId + "/suspend-member")));
                Thread.sleep(4500);
                assertThat(suspension.isDone()).as("신고 행은 3초가 지나도 계속 기다린다").isFalse();
                holder.rollback();

                Timed<HttpResponse<String>> done = suspension.get(10, TimeUnit.SECONDS);
                assertThat(done.result().statusCode()).isEqualTo(302);
                assertThat(done.elapsed()).isGreaterThan(Duration.ofSeconds(4));
            } finally {
                pool.shutdownNow();
            }
            assertThat(jdbc.queryForObject("select suspended_at is not null from member where id = ?", Boolean.class, targetId))
                    .isTrue();
        }
    }

    @Test
    void 정지_탈퇴_녹화방송_등록도_3초_뒤_끝나고_아무것도_남기지_않는다() throws Exception {
        try (var cluster = ClusterHarness.newCluster(dataDir)) {
            var a = cluster.start("A");
            a.member();
            Long memberId = onlyMemberId(a);
            var upload = new RecordedBroadcastService.Upload(new ByteArrayInputStream(new byte[] {1, 2, 3}), "late.mp4");

            try (Connection holder = lockRow(a, "member", memberId)) {
                assertTimesOut(() -> a.context().getBean(MemberService.class).suspend(memberId));
                assertTimesOut(() -> a.context().getBean(AccountDeletionService.class).delete(memberId, "password1"));
                assertTimesOut(() -> a.context().getBean(AccountDeletionService.class).execute(memberId));
                assertTimesOut(() -> a.context().getBean(RecordedBroadcastService.class).register(memberId, "늦은 방송", null, upload));
                holder.rollback();
            }

            assertThat(a.context().getBean(JdbcTemplate.class).queryForObject("select count(*) from member"
                    + " where deleted_at is null and suspended_at is null", Integer.class)).isOne();
            assertThat(a.context().getBean(RecordedBroadcastService.class).list()).isEmpty();
            try (var files = Files.walk(dataDir)) {
                assertThat(files.filter(file -> file.toString().endsWith(".mp4"))).isEmpty();
            }
        }
    }

    /** 한도는 잠금 시도마다 따로 세므로(줄 서기, 행 잠금) 여럿이 기다리면 3초를 넘을 수 있다. 그래도 끝없이 쌓이지 않고 모두 끝나는지 본다. */
    @Test
    void 여러_요청이_함께_기다려도_모두_한도_안에서_포기한다() throws Exception {
        try (var cluster = ClusterHarness.newCluster(dataDir)) {
            var a = cluster.start("A");
            TestLogin.Http member = a.member();

            ExecutorService pool = Executors.newFixedThreadPool(4);
            try (Connection holder = lockRow(a, "member", onlyMemberId(a))) {
                List<Future<Timed<HttpResponse<String>>>> waiting = new ArrayList<>();
                for (int i = 0; i < 4; i++) {
                    waiting.add(pool.submit(() -> timed(() -> member.startLive("늦은 라이브"))));
                    // 조금씩 어긋나게 보내 먼저 온 요청이 포기한 자리를 뒤 요청이 이어받게 한다
                    Thread.sleep(300);
                }
                for (var request : waiting) {
                    Timed<HttpResponse<String>> done = request.get(20, TimeUnit.SECONDS);
                    assertThat(done.result().statusCode()).isEqualTo(503);
                    // 시도 두 번(3초 + 3초)에 느린 CI 여유를 더한 값
                    assertThat(done.elapsed()).isBetween(AT_LEAST, Duration.ofSeconds(8));
                }
                holder.rollback();
            } finally {
                pool.shutdownNow();
            }
        }
    }

    private static void assertTimesOut(ThrowingCallable call) throws Exception {
        Timed<Void> attempt = timed(() -> {
            assertThatThrownBy(call).isInstanceOf(MemberLockTimeoutException.class);
            return null;
        });
        assertThat(attempt.elapsed()).isBetween(AT_LEAST, AT_MOST);
    }

    /** 새 연결의 트랜잭션으로 행을 잠근다. 부른 쪽이 rollback 할 때까지 쥐고 있는다. table 은 이 클래스의 상수 문자열만 받는다. */
    private static Connection lockRow(ClusterHarness.Instance instance, String table, Long id) throws SQLException {
        Connection connection = instance.context().getBean(DataSource.class).getConnection();
        connection.setAutoCommit(false);
        try (var lock = connection.prepareStatement("select id from " + table + " where id = ? for update")) {
            lock.setLong(1, id);
            lock.executeQuery();
        }
        return connection;
    }

    private static String lockTimeoutSetting(ClusterHarness.Instance instance) {
        return instance.context().getBean(JdbcTemplate.class).queryForObject("select current_setting('lock_timeout')", String.class);
    }

    private static Long onlyMemberId(ClusterHarness.Instance instance) {
        return instance.context().getBean(JdbcTemplate.class).queryForObject("select id from member", Long.class);
    }

    /** 결과와 걸린 시간. */
    private record Timed<T>(T result, Duration elapsed) {
    }

    private static <T> Timed<T> timed(Callable<T> call) throws Exception {
        long start = System.nanoTime();
        T result = call.call();
        return new Timed<>(result, Duration.ofNanos(System.nanoTime() - start));
    }
}
