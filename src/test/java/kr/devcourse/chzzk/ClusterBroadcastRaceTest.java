package kr.devcourse.chzzk;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import kr.devcourse.chzzk.live.LiveBroadcastService;
import kr.devcourse.chzzk.member.AccountDeletionService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * 탈퇴·라이브 시작 경쟁(#127)을 운영 DB 인 Postgres 에서 확인한다. 행 잠금의 동작은 DB 마다 달라 H2 로 도는
 * {@link BroadcastStartRaceTest} 만으로는 증거가 되지 않는다. 먼저 온 쪽은 인스턴스 A, 나중에 온 쪽은 인스턴스 B 에서 실행해
 * 자바 안의 잠금(synchronized)이 아니라 DB 의 행 잠금이 막는다는 것도 함께 확인한다. Docker 가 없으면 건너뛴다.
 */
@Testcontainers(disabledWithoutDocker = true)
class ClusterBroadcastRaceTest {

    @TempDir
    Path dataDir;

    @Test
    void A에서_탈퇴가_커밋되기_직전에_B로_온_라이브_시작은_기다렸다가_거절된다() throws Exception {
        try (var cluster = ClusterHarness.newCluster(dataDir)) {
            var a = cluster.start("A");
            var b = cluster.start("B");
            TestLogin.Http member = a.member();
            Long memberId = onlyMemberId(a);

            HttpResponse<String> late = startOnBWhileUncommittedOnA(a, b, member,
                    () -> a.context().getBean(AccountDeletionService.class).execute(memberId));

            assertThat(late.statusCode()).isEqualTo(401);
            assertThat(b.context().getBean(LiveBroadcastService.class).list()).isEmpty();
        }
    }

    @Test
    void 같은_회원이_A와_B에서_동시에_라이브를_시작하면_하나만_시작된다() throws Exception {
        try (var cluster = ClusterHarness.newCluster(dataDir)) {
            var a = cluster.start("A");
            var b = cluster.start("B");
            TestLogin.Http member = a.member();
            Long memberId = onlyMemberId(a);

            HttpResponse<String> late = startOnBWhileUncommittedOnA(a, b, member,
                    () -> a.context().getBean(LiveBroadcastService.class).start("A의 라이브", memberId));

            assertThat(late.statusCode()).isEqualTo(409);
            assertThat(b.context().getBean(LiveBroadcastService.class).list()).singleElement()
                    .satisfies(live -> assertThat(live.getTitle()).isEqualTo("A의 라이브"));
        }
    }

    /**
     * A 에서 first 를 실행하고 아직 커밋하지 않은 동안 B 에 라이브 시작을 요청한다. B 가 Postgres 의 잠금에서 기다리는 것을 확인한 뒤
     * A 를 커밋시키고 B 의 응답을 돌려준다.
     */
    private static HttpResponse<String> startOnBWhileUncommittedOnA(ClusterHarness.Instance a, ClusterHarness.Instance b,
                                                                    TestLogin.Http member, Runnable first) throws Exception {
        CountDownLatch firstDone = new CountDownLatch(1);
        CountDownLatch letFirstCommit = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            var transaction = new TransactionTemplate(a.context().getBean(PlatformTransactionManager.class));
            Future<?> holding = pool.submit(() -> transaction.executeWithoutResult(tx -> {
                first.run();
                firstDone.countDown();
                await(letFirstCommit);
            }));
            if (!firstDone.await(10, TimeUnit.SECONDS)) {
                holding.get(1, TimeUnit.SECONDS); // 먼저 온 쪽이 실패했다면 그 예외를 그대로 보여 준다
            }
            Future<HttpResponse<String>> waiting = pool.submit(() -> b.withSession(member).startLive("B의 라이브"));
            awaitLockWaiter(a, waiting);
            letFirstCommit.countDown();
            holding.get(10, TimeUnit.SECONDS);
            return waiting.get(10, TimeUnit.SECONDS);
        } finally {
            letFirstCommit.countDown();
            pool.shutdownNow();
        }
    }

    /** 이 데이터베이스에 잠금을 기다리는 연결이 생길 때까지 기다린다. 잠시 자는 것과 달리 B 가 정말 DB 잠금에서 멈췄음을 확인해 준다. */
    private static void awaitLockWaiter(ClusterHarness.Instance instance, Future<?> waiting) throws Exception {
        JdbcTemplate jdbc = instance.context().getBean(JdbcTemplate.class);
        Instant deadline = Instant.now().plus(Duration.ofSeconds(10));
        while (Instant.now().isBefore(deadline)) {
            assertThat(waiting.isDone()).as("B 의 시작은 A 가 커밋할 때까지 끝나지 않는다").isFalse();
            Integer waiters = jdbc.queryForObject("select count(*) from pg_stat_activity"
                    + " where datname = current_database() and wait_event_type = 'Lock'", Integer.class);
            if (waiters != null && waiters > 0) {
                return;
            }
            Thread.sleep(50);
        }
        throw new AssertionError("B 의 시작이 DB 잠금에서 기다리지 않았습니다");
    }

    private static void await(CountDownLatch latch) {
        try {
            if (!latch.await(20, TimeUnit.SECONDS)) {
                throw new IllegalStateException("먼저 온 쪽을 풀어 주는 신호가 오지 않았습니다");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    /** 이 클러스터의 하나뿐인 회원의 번호. 데이터베이스를 테스트마다 새로 만들므로 방금 가입한 회원이다. */
    private static Long onlyMemberId(ClusterHarness.Instance instance) {
        return instance.context().getBean(JdbcTemplate.class).queryForObject("select id from member", Long.class);
    }
}
