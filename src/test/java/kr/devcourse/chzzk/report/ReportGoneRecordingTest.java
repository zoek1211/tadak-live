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
 * 이미 없는 녹화방송의 신고를 "문제 없음"으로 닫을 때 남는 상태. 목록에서 빠지는지는 AdminReportWebTest 가 보고, 여기서는 운영자가
 * 문제 없다고 판단한 것(DISMISSED)이 아니라 대상이 사라진 것(TARGET_GONE)으로 기록되는지 본다.
 */
@SpringBootTest
class ReportGoneRecordingTest {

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
    void 지워진_녹화방송_신고를_문제_없음으로_닫으면_대상_없음으로_남는다() {
        Long reportId = repository.saveAndFlush(new Report(1L, ReportTargetType.RECORDED, 987_654L, ReportReason.HATE, null)).getId();

        service.dismiss(reportId);

        assertThat(repository.findById(reportId).orElseThrow().getStatus()).isEqualTo(ReportStatus.TARGET_GONE);
    }
}
