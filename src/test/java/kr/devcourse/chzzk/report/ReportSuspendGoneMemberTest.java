package kr.devcourse.chzzk.report;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * 이용 정지의 안전망 갈래: 열린 회원 신고가 가리키는 회원이 없을 때. 평소에는 생기지 않는다(회원이 탈퇴하면 탈퇴 리스너가 그 회원의 신고를
 * 먼저 닫는다). 웹으로는 이 상태를 만들 수 없어 신고 행을 직접 넣는다. 이때 신고는 닫히되 "정지했다"는 결과는 돌려주지 않아야 한다:
 * 컨트롤러가 그 결과로 감사 기록을 남기므로, 일어나지 않은 정지가 기록되면 안 된다.
 */
@SpringBootTest
class ReportSuspendGoneMemberTest {

    @TempDir
    static Path dataDir;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("chzzk.data-dir", dataDir::toString);
    }

    @Autowired
    ReportService service;
    @Autowired
    ReportRepository repository;

    @Test
    void 정지할_회원이_없으면_신고만_닫고_정지된_회원을_돌려주지_않는다() {
        Long reportId = repository.saveAndFlush(new Report(1L, ReportTargetType.MEMBER, 987_654L, ReportReason.HATE, null)).getId();

        assertThat(service.suspendMember(reportId)).isEmpty();

        assertThat(repository.findById(reportId).orElseThrow().getStatus()).isEqualTo(ReportStatus.TARGET_GONE);
    }
}
