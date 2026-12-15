package kr.devcourse.chzzk.member;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

interface MemberRepository extends JpaRepository<Member, Long> {

    Optional<Member> findByLoginId(String loginId);

    boolean existsByLoginId(String loginId);

    /** 이 회원이 탈퇴했는지(DeletedMemberFilter 가 로그인된 요청마다 부른다. 기본 키 조건이라 가볍다). */
    boolean existsByIdAndDeletedAtIsNotNull(Long id);
}
