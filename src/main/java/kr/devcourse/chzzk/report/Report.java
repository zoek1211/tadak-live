package kr.devcourse.chzzk.report;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;

/**
 * 신고 한 건: 누가(신고한 회원) 무엇을(대상 종류·번호) 왜(사유·설명) 신고했는지와 처리 상태.
 *
 * <p>같은 회원이 같은 대상을 두 번 신고할 수 없다. 서비스가 먼저 확인하지만 동시에 두 요청이 오면 둘 다 통과할 수 있으므로,
 * 마지막 방어선은 DB 유일 제약이다. 대상은 종류와 번호로만 든다(연관 관계 없음): 대상이 지워져도 신고는 남아
 * 운영자 화면에 "이미 삭제됨"으로 보여야 하기 때문이다.
 */
@Entity
@Table(name = "report", uniqueConstraints = @UniqueConstraint(
        name = Report.UNIQUE_REPORTER_TARGET, columnNames = {"reporter_id", "target_type", "target_id"}))
class Report {

    /** "같은 회원이 같은 대상을 두 번 신고할 수 없다"를 지키는 유일 제약의 이름(소문자). 위반을 알아볼 때 쓴다. */
    static final String UNIQUE_REPORTER_TARGET = "uk_report_reporter_target";

    static final int MAX_DESCRIPTION_LENGTH = 200;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "reporter_id", nullable = false)
    private Long reporterId;

    @Enumerated(EnumType.STRING)
    @Column(name = "target_type", nullable = false, length = 20)
    private ReportTargetType targetType;

    @Column(name = "target_id", nullable = false)
    private Long targetId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ReportReason reason;

    /** 선택 설명. 없으면 null. */
    @Column(length = MAX_DESCRIPTION_LENGTH)
    private String description;

    @Column(nullable = false)
    private Instant createdAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ReportStatus status;

    protected Report() {
        // JPA 가 쓰는 기본 생성자
    }

    Report(Long reporterId, ReportTargetType targetType, Long targetId, ReportReason reason, String description) {
        this.reporterId = reporterId;
        this.targetType = targetType;
        this.targetId = targetId;
        this.reason = reason;
        this.description = description;
        this.createdAt = Instant.now();
        this.status = ReportStatus.OPEN;
    }

    /** 처리 결과를 적고 닫는다. 이미 닫힌 신고는 처음 닫힌 이유를 지킨다. */
    void close(ReportStatus result) {
        if (status == ReportStatus.OPEN) {
            status = result;
        }
    }

    Long getId() {
        return id;
    }

    Long getReporterId() {
        return reporterId;
    }

    ReportTargetType getTargetType() {
        return targetType;
    }

    Long getTargetId() {
        return targetId;
    }

    ReportReason getReason() {
        return reason;
    }

    String getDescription() {
        return description;
    }

    Instant getCreatedAt() {
        return createdAt;
    }

    ReportStatus getStatus() {
        return status;
    }
}
