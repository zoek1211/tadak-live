package kr.devcourse.chzzk.report;

import jakarta.persistence.LockModeType;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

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

    /**
     * 같은 대상의 처리 안 된 신고를 행 잠금(SELECT … FOR UPDATE)으로 읽는다. 운영자 처리(삭제·정지·닫기)가 시작할 때 부른다:
     * 같은 대상을 동시에 처리하려는 두 번째 요청은 첫 번째가 커밋할 때까지 여기서 기다리고, 그 뒤에는 열린 신고가 없어 "이미 처리함"으로 끝난다.
     * 번호순으로 잠가 두 요청이 서로 다른 순서로 잠그다 교착하지 않게 한다.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from Report r where r.targetType = :type and r.targetId = :targetId and r.status = :status order by r.id")
    List<Report> lockByTarget(@Param("type") ReportTargetType type, @Param("targetId") Long targetId,
                              @Param("status") ReportStatus status);
}
