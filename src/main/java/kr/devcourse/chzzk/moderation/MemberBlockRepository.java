package kr.devcourse.chzzk.moderation;

import java.util.List;
import java.util.Set;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** 차단 저장소. 패키지 밖에서는 {@link BlockService}로만 쓴다. */
interface MemberBlockRepository extends JpaRepository<MemberBlock, Long> {

    /** 이 회원이 차단한 회원 번호들. 화면을 그릴 때마다 부르므로 행 전체가 아니라 번호만 읽는다. */
    @Query("select b.blockedId from MemberBlock b where b.blockerId = :blockerId")
    Set<Long> findBlockedIds(@Param("blockerId") Long blockerId);

    boolean existsByBlockerIdAndBlockedId(Long blockerId, Long blockedId);

    /** 최근에 차단한 순. */
    List<MemberBlock> findByBlockerIdOrderByCreatedAtDescIdDesc(Long blockerId);

    /**
     * 차단 행을 지우되, 그 행의 차단한 회원이 blockerId 일 때만 지운다. "내 것인지 확인"과 "지우기"를 한 문장으로 해서
     * 확인과 삭제 사이에 틈이 없다. 지운 행 수(0 또는 1)를 돌려준다.
     */
    @Modifying
    @Query("delete from MemberBlock b where b.id = :id and b.blockerId = :blockerId")
    int deleteOwned(@Param("id") Long id, @Param("blockerId") Long blockerId);

    /** 이 회원이 차단했거나 차단당한 행을 모두 지운다(탈퇴). 벌크 삭제라 영속성 컨텍스트를 거치지 않는다. */
    @Modifying(flushAutomatically = true)
    @Query("delete from MemberBlock b where b.blockerId = :memberId or b.blockedId = :memberId")
    int deleteInvolving(@Param("memberId") Long memberId);
}
