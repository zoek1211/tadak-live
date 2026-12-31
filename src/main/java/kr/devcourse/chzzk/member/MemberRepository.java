package kr.devcourse.chzzk.member;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface MemberRepository extends JpaRepository<Member, Long> {

    Optional<Member> findByLoginId(String loginId);

    boolean existsByLoginId(String loginId);

    /**
     * 이 회원이 탈퇴했거나 이용이 정지됐는지: 세션을 더 쓸 수 없는 회원인가.
     * DeletedMemberFilter 가 로그인된 요청마다 부른다. 기본 키 조건이라 가볍다.
     * 파생 쿼리 이름으로는 (탈퇴 or 정지)를 읽기 좋게 쓸 수 없어 JPQL 로 적는다.
     */
    @Query("select count(m) > 0 from Member m where m.id = :id and (m.deletedAt is not null or m.suspendedAt is not null)")
    boolean isDeletedOrSuspended(@Param("id") Long id);

    /**
     * 회원을 행 잠금(SELECT … FOR UPDATE)으로 읽는다. 탈퇴·정지와 방송 만들기가 같은 행을 잠가 순서대로 실행된다(#127).
     * 잠금은 트랜잭션이 끝날 때 풀린다. <strong>그 트랜잭션에서 회원을 처음 읽는 곳이어야 한다:</strong> 이미 읽어 둔 엔티티가 있으면
     * 하이버네이트가 잠그기만 하고 옛 값을 그대로 돌려줘, 기다리는 동안 커밋된 탈퇴·정지를 놓친다.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select m from Member m where m.id = :id")
    Optional<Member> lockById(@Param("id") Long id);
}
