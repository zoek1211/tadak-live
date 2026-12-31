package kr.devcourse.chzzk;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import jakarta.persistence.EntityManager;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Duration;
import javax.sql.DataSource;
import kr.devcourse.chzzk.member.MemberService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.JdbcUtils;
import org.springframework.orm.jpa.JpaTransactionManager;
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
            var a = cluster.start("A",
                    "--spring.datasource.hikari.connection-init-sql=set idle_in_transaction_session_timeout = '1s'");
            TestLogin.Http member = a.member();

            Connection stuck = a.context().getBean(DataSource.class).getConnection();
            try {
                stuck.setAutoCommit(false);
                try (var lock = stuck.createStatement()) {
                    lock.execute("select id from member for update");
                }
                // 멈춘 쪽이 아무것도 하지 않아도, 기다리던 요청이 3초 한도 전에 잠금을 얻는다
                assertThat(member.startLive("풀린 뒤 시작한 라이브").statusCode()).isEqualTo(200);
                assertThatThrownBy(stuck::commit).as("뒤늦게 깨어난 쪽의 커밋").isInstanceOf(SQLException.class);
            } finally {
                // 이미 끊긴 연결이라 닫을 때의 롤백도 실패한다. 그 예외는 볼 것이 없어 버린다
                JdbcUtils.closeConnection(stuck);
            }
            // 끊긴 연결은 풀에서 빠지고 다음 요청은 새 연결을 쓴다
            assertThat(member.get("/broadcasts").statusCode()).isEqualTo(200);
        }
    }

    @Test
    void 쿼리가_끝나지_않는_트랜잭션은_취소돼_회원_행_잠금이_풀린다() throws Exception {
        try (var cluster = ClusterHarness.newCluster(dataDir)) {
            var a = cluster.start("A", "--spring.transaction.default-timeout=2s");
            TestLogin.Http member = a.member();
            Long memberId = a.context().getBean(JdbcTemplate.class).queryForObject("select id from member", Long.class);
            EntityManager entityManager = a.context().getBean(EntityManager.class);

            long start = System.nanoTime();
            assertThatThrownBy(() -> a.context().getBean(TransactionTemplate.class).executeWithoutResult(status -> {
                a.context().getBean(MemberService.class).lock(memberId);
                entityManager.createNativeQuery("select 1 from pg_sleep(20)").getSingleResult();
            })).isInstanceOf(RuntimeException.class);

            // 위쪽은 느린 CI 를 위한 여유다. 20초를 다 기다렸으면 실패한다
            assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(10));
            assertThat(member.startLive("풀린 뒤 시작한 라이브").statusCode()).isEqualTo(200);
        }
    }

    @Test
    void 운영_설정의_한도는_둘_다_30초다() throws Exception {
        try (var cluster = ClusterHarness.newCluster(dataDir)) {
            var a = cluster.start("A");

            assertThat(a.context().getBean(JdbcTemplate.class).queryForObject(
                    "select current_setting('idle_in_transaction_session_timeout')", String.class)).isEqualTo("30s");
            assertThat(a.context().getBean(JpaTransactionManager.class).getDefaultTimeout()).isEqualTo(30);
        }
    }
}
