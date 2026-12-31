package kr.devcourse.chzzk.member;

import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import java.util.Optional;
import org.hibernate.exception.LockTimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;
import org.springframework.data.repository.query.Param;

/** 회원 저장소. 회원 행을 잠글 때는 {@link #lockById}만 쓴다. */
interface MemberRepository extends JpaRepository<Member, Long>, MemberLockHolding {

    /** 회원 행의 잠금을 기다리는 한도(밀리초, #179). 한도가 없으면 멈춘 탈퇴 하나 뒤에 요청이 쌓여 모두가 함께 쓰는 DB 연결을 다 쥘 수 있다. */
    String LOCK_TIMEOUT_MILLIS = "3000";

    /** 인터페이스에는 private 필드를 둘 수 없어 상수로 둔다. {@link #lockById}만 쓴다. */
    Logger LOG = LoggerFactory.getLogger(MemberRepository.class);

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
     *
     * <p>잠금을 쥔 쪽에도 한도가 있다(#191): 이 트랜잭션이 {@code chzzk.member.lock-holding-limit} 안에 끝나지 않으면 DB 가 연결을 끊고 되돌린다.
     *
     * @throws MemberLockTimeoutException {@link #LOCK_TIMEOUT_MILLIS} 안에 잠그지 못함. 트랜잭션은 되돌려야 한다
     */
    default Optional<Member> lockById(Long id) {
        // 잠그기 전에 건다: 잠근 직후에 멈춰도 한도가 듣게
        limitCurrentTransaction();
        try {
            return lockRowById(id);
        } catch (PessimisticLockingFailureException e) {
            // 스프링은 교착도 같은 종류의 예외로 바꾼다. 다른 DB 문제를 "잠시 뒤 다시"로 감추지 않게 시간 초과만 골라 바꾼다
            if (isLockTimeout(e)) {
                // 모든 시간 초과가 지나는 이곳에서 한 번만 남긴다. 하이버네이트가 남기는 DB 오류 문구에는 회원 번호가 없다.
                // 스택은 남기지 않는다: 원인은 늘 같은 잠금 쿼리라 더 알려 주는 것이 없다
                LOG.warn("회원 행 잠금 대기 시간 초과(한도 {}ms): 회원 번호={}", LOCK_TIMEOUT_MILLIS, id);
                throw new MemberLockTimeoutException(e);
            }
            throw e;
        }
    }

    /**
     * {@link #lockById}가 쓰는 쿼리. 직접 부르지 않는다: 시간 초과가 안내로 바뀌지 않는다.
     *
     * <p>한도는 이 쿼리에만 걸린다. Postgres 에서 하이버네이트는 이 힌트를 쿼리 앞의 {@code set local lock_timeout}으로 바꾸고,
     * 쿼리가 끝나면 원래 값으로 되돌린다. 실패하면 되돌리지 않지만 {@code set local}은 롤백과 함께 사라져 풀의 연결에 남지 않는다.
     * Postgres 는 한도를 잠금을 얻으려는 시도마다 따로 센다: 같은 행을 여럿이 기다리면 줄 서기와 행 잠금을 차례로 기다려 3초를 넘길 수 있다.
     * H2 는 이 힌트를 무시하고 연결의 기본 한도(2초)를 쓴다.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = LOCK_TIMEOUT_MILLIS))
    @Query("select m from Member m where m.id = :id")
    Optional<Member> lockRowById(@Param("id") Long id);

    /** 잠금 대기 시간 초과인가(Postgres 55P03, H2 50200). DB 마다 다른 오류 번호는 하이버네이트가 한 예외로 모아 준다. */
    private static boolean isLockTimeout(Throwable e) {
        for (Throwable cause = e; cause != null; cause = cause.getCause()) {
            if (cause instanceof LockTimeoutException) {
                return true;
            }
        }
        return false;
    }
}
