package kr.devcourse.chzzk.member;

import java.time.Instant;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** 로그인 유지 토큰 저장소. 삭제는 모두 조건 한 번의 delete 문이라, 이미 지워진 행을 동시에 지워도 오류가 나지 않는다. */
interface RememberedLoginRepository extends JpaRepository<RememberedLogin, String> {

    /** 아직 만료되지 않은 토큰인지. 되살린 세션의 요청마다 부른다. 기본 키 조건이라 가볍다. */
    boolean existsByTokenHashAndExpiresAtAfter(String tokenHash, Instant now);

    /** 이 토큰 하나(기기 하나)를 지운다. */
    @Modifying
    @Query("delete from RememberedLogin r where r.tokenHash = :tokenHash")
    void deleteByTokenHash(@Param("tokenHash") String tokenHash);

    /** 이 회원의 모든 기기를 지운다. */
    @Modifying
    @Query("delete from RememberedLogin r where r.memberId = :memberId")
    void deleteByMemberId(@Param("memberId") Long memberId);

    /** 이 토큰을 새 로그인이 대신한 것으로 표시하고 바로 만료시킨다. 이미 끝난 토큰은 그대로 둔다. */
    @Modifying
    @Query("update RememberedLogin r set r.replacedAt = :now, r.expiresAt = :now"
            + " where r.tokenHash = :tokenHash and r.expiresAt > :now")
    void replaceByTokenHash(@Param("tokenHash") String tokenHash, @Param("now") Instant now);

    boolean existsByTokenHashAndReplacedAtIsNotNull(String tokenHash);

    /** 만료된 행을 지운다. 새 로그인이 대신한 행은 replacedBefore 보다 먼저 바뀐 것만 지운다. */
    @Modifying
    @Query("delete from RememberedLogin r where (r.replacedAt is null and r.expiresAt <= :now) or r.replacedAt <= :replacedBefore")
    void deleteExpired(@Param("now") Instant now, @Param("replacedBefore") Instant replacedBefore);
}
