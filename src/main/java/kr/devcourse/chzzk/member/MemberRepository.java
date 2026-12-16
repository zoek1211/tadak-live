package kr.devcourse.chzzk.member;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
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
}
