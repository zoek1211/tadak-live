package kr.devcourse.chzzk.member;

import jakarta.persistence.EntityManager;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;

/**
 * Postgres 17 의 transaction_timeout 을 이 트랜잭션에만 건다. 스프링 데이터가 이름(Impl)으로 찾아 {@link MemberRepository}에 붙인다.
 *
 * <p>모든 트랜잭션에 걸지 않는 이유: 회원 행을 쥐지 않는 일까지 끊긴다. 특히 결제 승인 뒤의 확정이 끊기면 돈만 빠져나간 주문이 남고,
 * 시작할 때의 스키마 변경도 끊긴다. 스프링의 {@code @Transactional(timeout)}을 쓰지 않는 이유: 앱이 시간을 재므로,
 * 쿼리 없이 멈춘 코드나 통째로 멈춘 앱이 쥔 잠금은 풀지 못한다. transaction_timeout 은 DB 가 재고 연결을 끊는다.
 */
class MemberLockHoldingImpl implements MemberLockHolding {

    private final EntityManager entityManager;
    private final Duration limit;

    /** @param limit 한도. 0이면 걸지 않는다(단독 모드의 H2 에는 이 설정이 없다) */
    MemberLockHoldingImpl(EntityManager entityManager, @Value("${chzzk.member.lock-holding-limit:0s}") Duration limit) {
        this.entityManager = entityManager;
        this.limit = limit;
    }

    @Override
    public void limitCurrentTransaction() {
        if (limit.isPositive()) {
            // set local 과 같다(세 번째 인자 true). set 문에는 값을 매개변수로 넘길 수 없어 함수를 쓴다
            entityManager.createNativeQuery("select set_config('transaction_timeout', :millis, true)")
                    .setParameter("millis", String.valueOf(limit.toMillis())).getSingleResult();
        }
    }
}
