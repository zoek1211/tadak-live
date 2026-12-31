package kr.devcourse.chzzk.member;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.sql.SQLException;
import org.hibernate.exception.LockAcquisitionException;
import org.hibernate.exception.LockTimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.QueryTimeoutException;

/**
 * 회원 행 잠금의 실패 중 시간 초과만 "잠시 뒤 다시" 안내로 바뀌는지(#179). 교착은 원하는 순간에 만들기 어려워 쿼리만 가짜로 바꾼다.
 * 실제 DB 가 내는 예외는 MemberLockTimeoutWebTest(H2)와 ClusterMemberLockTimeoutTest(Postgres)가 확인한다.
 */
class MemberRepositoryLockTimeoutTest {

    private static final Long MEMBER_ID = 1L;

    final MemberRepository members = mock(MemberRepository.class);

    @BeforeEach
    void setUp() {
        when(members.lockById(MEMBER_ID)).thenCallRealMethod();
    }

    @Test
    void 잠금_대기_시간_초과는_안내용_예외로_바꾼다() {
        var failure = new CannotAcquireLockException("시간 초과",
                new LockTimeoutException("시간 초과", new SQLException("시간 초과", "55P03"), null));
        when(members.lockRowById(MEMBER_ID)).thenThrow(failure);

        assertThatThrownBy(() -> members.lockById(MEMBER_ID))
                .isInstanceOf(MemberLockTimeoutException.class).hasCause(failure);
    }

    @Test
    void 교착은_바꾸지_않고_그대로_드러낸다() {
        // 스프링은 교착도 시간 초과와 같은 CannotAcquireLockException 으로 바꾼다
        var failure = new CannotAcquireLockException("교착",
                new LockAcquisitionException("교착", new SQLException("교착", "40P01"), null));
        when(members.lockRowById(MEMBER_ID)).thenThrow(failure);

        assertThatThrownBy(() -> members.lockById(MEMBER_ID)).isSameAs(failure);
    }

    @Test
    void 취소된_쿼리도_바꾸지_않는다() {
        var failure = new QueryTimeoutException("쿼리 취소");
        when(members.lockRowById(MEMBER_ID)).thenThrow(failure);

        assertThatThrownBy(() -> members.lockById(MEMBER_ID)).isSameAs(failure);
    }
}
