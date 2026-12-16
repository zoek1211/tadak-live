package kr.devcourse.chzzk.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.nio.file.Path;
import java.sql.SQLException;
import java.util.Optional;
import kr.devcourse.chzzk.comment.BroadcastKind;
import kr.devcourse.chzzk.comment.CommentService;
import kr.devcourse.chzzk.comment.CommentService.CommentSummary;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * 거의 동시에 온 같은 신고 두 건(SPEC-ugc-moderation.md 가정 1): 둘 다 "이미 신고했나" 확인을 통과한 뒤 DB 유일 제약에서 갈린다.
 * 웹 테스트로는 이 순간을 만들 수 없어(확인이 먼저 막는다) 저장소를 직접 다뤄 확인한다.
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

    /** 확인(exists)은 통과시키고 저장에서 주어진 예외를 던지는 저장소로 만든 서비스. */
    private static ReportService serviceWhoseSaveFails(RuntimeException failure) {
        ReportRepository reports = mock(ReportRepository.class);
        when(reports.existsByReporterIdAndTargetTypeAndTargetId(any(), any(), any())).thenReturn(false);
        when(reports.saveAndFlush(any())).thenThrow(failure);
        CommentService comments = mock(CommentService.class);
        when(comments.find(7L)).thenReturn(Optional.of(
                new CommentSummary(7L, 2L, "작성자", "본문", BroadcastKind.RECORDED, 3L)));
        return new ReportService(reports, comments, null, null);
    }

    private static DataIntegrityViolationException violationOf(String constraintName) {
        return new DataIntegrityViolationException("위반",
                new ConstraintViolationException("위반", new SQLException("위반"), constraintName));
    }

    @Test
    void 확인을_통과한_뒤_유일_제약에_걸리면_이미_신고했다고_안내한다() {
        ReportService service = serviceWhoseSaveFails(violationOf("UK_REPORT_REPORTER_TARGET_INDEX_8"));

        assertThatThrownBy(() -> service.submit(ReportRequestType.COMMENT, 7L, 1L, "SPAM", null))
                .isInstanceOf(InvalidReportException.class).hasMessageContaining("이미 신고한 대상입니다");
    }

    @Test
    void 다른_제약_위반은_이미_신고함으로_가리지_않고_그대로_던진다() {
        DataIntegrityViolationException other = violationOf("fk_report_something_else");
        DataIntegrityViolationException nameless = new DataIntegrityViolationException("이름 없는 위반");

        assertThatThrownBy(() -> serviceWhoseSaveFails(other).submit(ReportRequestType.COMMENT, 7L, 1L, "SPAM", null))
                .isSameAs(other);
        assertThatThrownBy(() -> serviceWhoseSaveFails(nameless).submit(ReportRequestType.COMMENT, 7L, 1L, "SPAM", null))
                .isSameAs(nameless);
    }

    /** 위 두 테스트는 제약 이름을 손으로 적었다. 실제 DB 가 내는 위반도 같은 이름으로 알아보는지 확인한다. */
    @Test
    void 실제_DB의_유일_제약_위반을_중복_신고로_알아본다() {
        repository.saveAndFlush(new Report(1L, ReportTargetType.COMMENT, 77L, ReportReason.SPAM, null));

        DataIntegrityViolationException violation = catchThrowableOfType(DataIntegrityViolationException.class,
                () -> repository.saveAndFlush(new Report(1L, ReportTargetType.COMMENT, 77L, ReportReason.OTHER, null)));

        assertThat(violation).isNotNull();
        assertThat(ReportService.isDuplicateReport(violation)).isTrue();
    }
}
