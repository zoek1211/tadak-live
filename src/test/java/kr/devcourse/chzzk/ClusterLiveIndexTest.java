package kr.devcourse.chzzk;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * 내 라이브 기록용 색인(#146)이 운영과 같은 Postgres 에도 생긴다. ddl-auto=update 는 DDL 이 실패해도 경고만 남기고
 * 앱을 띄우므로, 색인이 빠져도 화면으로는 알 수 없다. H2 쪽은 {@link LegacyLiveSchemaTest} 가 본다.
 * Docker 가 없으면 건너뛴다.
 */
@Testcontainers(disabledWithoutDocker = true)
class ClusterLiveIndexTest {

    private static final String INDEX = "ix_live_broadcast_owner_history";

    @TempDir
    Path dataDir;

    @Test
    void 새_DB와_색인이_없던_테이블_모두에_라이브_기록_색인이_생긴다() throws Exception {
        try (var cluster = ClusterHarness.newCluster(dataDir)) {
            try (var fresh = cluster.start("A")) {
                JdbcTemplate jdbc = jdbc(fresh);
                assertThatIndexExists(jdbc);
                // 색인을 선언하기 전에 만들어진 운영 테이블과 같은 상태로 되돌린다
                jdbc.execute("drop index " + INDEX);
                assertThat(indexDefinitions(jdbc)).isEmpty();
            }

            assertThatIndexExists(jdbc(cluster.start("B")));
        }
    }

    private static JdbcTemplate jdbc(ClusterHarness.Instance instance) {
        return instance.context().getBean(JdbcTemplate.class);
    }

    /** 이름만이 아니라 열 순서(거르는 열 다음에 정렬하는 열)까지 본다. */
    private static void assertThatIndexExists(JdbcTemplate jdbc) {
        assertThat(indexDefinitions(jdbc)).singleElement().asString()
                .endsWith("(owner_id, status, started_at)");
    }

    private static List<String> indexDefinitions(JdbcTemplate jdbc) {
        return jdbc.queryForList(
                "select indexdef from pg_indexes where tablename = 'live_broadcast' and indexname = ?", String.class, INDEX);
    }
}
