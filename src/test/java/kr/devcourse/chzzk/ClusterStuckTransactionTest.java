package kr.devcourse.chzzk;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import jakarta.persistence.EntityManager;
import java.nio.file.Path;
import java.time.Duration;
import kr.devcourse.chzzk.member.MemberService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * 회원 행 잠금을 쥔 트랜잭션이 멈춰도 정한 시간 안에 잠금이 풀리는지 운영 DB 인 Postgres 에서 확인한다(#191).
 * 기다리는 쪽의 한도는 {@link ClusterMemberLockTimeoutTest}에 있다. 30초를 기다리지 않게 한도를 줄여서 띄운다.
 */
@Testcontainers(disabledWithoutDocker = true)
class ClusterStuckTransactionTest {

    @TempDir
    Path dataDir;

    @Test
    void 쿼리_없이_멈춘_트랜잭션은_연결이_끊겨_회원_행_잠금이_풀린다() throws Exception {
        try (var cluster = ClusterHarness.newCluster(dataDir)) {
            var a = cluster.start("A", "--chzzk.member.lock-holding-limit=1s");
            TestLogin.Http member = a.member();
            // 기다리는 요청은 한도가 기본값인 인스턴스로 보낸다: 같은 1초를 받으면 잠금을 얻자마자 그쪽도 끊길 수 있다
            TestLogin.Http waiting = cluster.start("B").withSession(member);
            Long memberId = onlyMemberId(a);

            assertThatThrownBy(() -> a.context().getBean(TransactionTemplate.class).executeWithoutResult(status -> {
                a.context().getBean(MemberService.class).lock(memberId);
                // 멈춘 쪽이 아무것도 하지 않아도, 기다리던 요청이 3초 한도 전에 잠금을 얻는다
                assertThat(startLive(waiting)).isEqualTo(200);
            })).as("뒤늦게 깨어난 쪽의 커밋").isNotInstanceOf(AssertionError.class);

            // 끊긴 연결은 풀에서 빠지고 다음 요청은 새 연결을 쓴다
            assertThat(member.get("/broadcasts").statusCode()).isEqualTo(200);
        }
    }

    @Test
    void 쿼리가_끝나지_않는_트랜잭션도_끊겨_회원_행_잠금이_풀린다() throws Exception {
        try (var cluster = ClusterHarness.newCluster(dataDir)) {
            var a = cluster.start("A", "--chzzk.member.lock-holding-limit=1s");
            TestLogin.Http member = a.member();
            Long memberId = onlyMemberId(a);
            EntityManager entityManager = a.context().getBean(EntityManager.class);

            long start = System.nanoTime();
            assertThatThrownBy(() -> a.context().getBean(TransactionTemplate.class).executeWithoutResult(status -> {
                a.context().getBean(MemberService.class).lock(memberId);
                entityManager.createNativeQuery("select 1 from pg_sleep(20)").getSingleResult();
            })).isInstanceOf(RuntimeException.class);

            // 위쪽은 느린 CI 를 위한 여유다. 20초를 다 기다렸으면 실패한다
            assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(10));
            assertThat(startLive(member)).isEqualTo(200);
        }
    }

    /** 결제 확정처럼 회원 행을 쥐지 않는 트랜잭션에는 걸리지 않아야 한다: 끊기면 돈만 빠져나간 주문이 남는다. */
    @Test
    void 기본_한도는_30초이고_회원_행을_잠근_트랜잭션에만_걸린다() throws Exception {
        try (var cluster = ClusterHarness.newCluster(dataDir)) {
            // 연결이 하나뿐이라 앞 트랜잭션이 쓴 연결을 뒤 트랜잭션이 다시 쓴다
            var a = cluster.start("A", "--spring.datasource.hikari.maximum-pool-size=1");
            a.member();
            Long memberId = onlyMemberId(a);
            TransactionTemplate transaction = a.context().getBean(TransactionTemplate.class);

            assertThat(transaction.<String>execute(status -> {
                a.context().getBean(MemberService.class).lock(memberId);
                return transactionTimeout(a);
            })).isEqualTo("30s");
            assertThat(transaction.<String>execute(status -> transactionTimeout(a))).isEqualTo("0");
        }
    }

    private static String transactionTimeout(ClusterHarness.Instance instance) {
        return instance.context().getBean(JdbcTemplate.class)
                .queryForObject("select current_setting('transaction_timeout')", String.class);
    }

    private static Long onlyMemberId(ClusterHarness.Instance instance) {
        return instance.context().getBean(JdbcTemplate.class).queryForObject("select id from member", Long.class);
    }

    /** 응답 코드만 돌려준다. 트랜잭션 콜백 안에서 부를 수 있게 검사 예외를 감싼다. */
    private static int startLive(TestLogin.Http member) {
        try {
            return member.startLive("풀린 뒤 시작한 라이브").statusCode();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
