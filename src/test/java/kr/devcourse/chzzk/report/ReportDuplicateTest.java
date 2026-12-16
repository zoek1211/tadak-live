package kr.devcourse.chzzk.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * 같은 신고를 두 번 저장하면 실제 DB 가 내는 유일 제약 위반을 "중복 신고"로 알아보는지 본다(SPEC-ugc-moderation.md 가정 1).
 * 실제 DB 가 필요한 것만 여기 두고, 스프링 없이 볼 수 있는 분기는 ReportDuplicateUnitTest 에 있다.
 */
@SpringBootTest
class ReportDuplicateTest {

    @TempDir
    static Path dataDir;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("chzzk.data-dir", dataDir::toString);
    }

    @Autowired
    ReportRepository repository;

    /** ReportDuplicateUnitTest 는 제약 이름을 손으로 적었다. 실제 DB 가 내는 위반도 같은 이름으로 알아보는지 확인한다. */
    @Test
    void 실제_DB의_유일_제약_위반을_중복_신고로_알아본다() {
        repository.saveAndFlush(new Report(1L, ReportTargetType.COMMENT, 77L, ReportReason.SPAM, null));

        DataIntegrityViolationException violation = catchThrowableOfType(DataIntegrityViolationException.class,
                () -> repository.saveAndFlush(new Report(1L, ReportTargetType.COMMENT, 77L, ReportReason.OTHER, null)));

        assertThat(violation).isNotNull();
        assertThat(ReportService.isDuplicateReport(violation)).isTrue();
    }
}
