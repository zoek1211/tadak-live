package kr.devcourse.chzzk.report;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

/** 신고 저장소. */
interface ReportRepository extends JpaRepository<Report, Long> {

    boolean existsByReporterIdAndTargetTypeAndTargetId(Long reporterId, ReportTargetType targetType, Long targetId);

    long countByStatus(ReportStatus status);

    /** 최신순. 같은 시각이면 나중에 저장된(번호가 큰) 것이 먼저. */
    List<Report> findByStatusOrderByCreatedAtDescIdDesc(ReportStatus status);

    List<Report> findByTargetTypeAndTargetIdAndStatus(ReportTargetType targetType, Long targetId, ReportStatus status);

    /** 회원이 한 신고를 모두 지운다(탈퇴). 벌크 삭제라 영속성 컨텍스트를 거치지 않는다. */
    @Modifying(flushAutomatically = true)
    @Query("delete from Report r where r.reporterId = :reporterId")
    void deleteByReporter(Long reporterId);
}
