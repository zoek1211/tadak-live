package kr.devcourse.chzzk.member;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.sql.SQLException;
import org.hibernate.exception.LockAcquisitionException;
import org.hibernate.exception.LockTimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.QueryTimeoutException;

/**
 * 회원 행 잠금의 실패 중 시간 초과만 "잠시 뒤 다시" 안내로 바뀌고 로그에 남는지(#179). 교착은 원하는 순간에 만들기 어려워 쿼리만 가짜로 바꾼다.
 * 실제 DB 가 내는 예외는 MemberLockTimeoutWebTest(H2)와 ClusterMemberLockTimeoutTest(Postgres)가 확인한다.
 */
// 경고 한 줄을 읽으려고 출력을 붙잡는다
@ExtendWith(OutputCaptureExtension.class)
class MemberRepositoryLockTimeoutTest {

    private static final Long MEMBER_ID = 4179L;
    private static final String LOG_LINE = "회원 행 잠금 대기 시간 초과";

    final MemberRepository members = mock(MemberRepository.class);

    @BeforeEach
    void setUp() {
        when(members.lockById(MEMBER_ID)).thenCallRealMethod();
    }

    @Test
    void 잠금_대기_시간_초과는_안내용_예외로_바꾸고_회원_번호를_한_번_남긴다(CapturedOutput output) {
        var failure = new CannotAcquireLockException("시간 초과",
                new LockTimeoutException("시간 초과", new SQLException("시간 초과", "55P03"), null));
        when(members.lockRowById(MEMBER_ID)).thenThrow(failure);

        assertThatThrownBy(() -> members.lockById(MEMBER_ID))
                .isInstanceOf(MemberLockTimeoutException.class).hasCause(failure);
        assertThat(output.getAll()).containsOnlyOnce(LOG_LINE).contains("WARN")
                .contains("한도 3000ms").contains("회원 번호=4179");
    }

    @Test
    void 교착은_바꾸지_않고_시간_초과_로그도_남기지_않는다(CapturedOutput output) {
        // 스프링은 교착도 시간 초과와 같은 CannotAcquireLockException 으로 바꾼다
        var failure = new CannotAcquireLockException("교착",
                new LockAcquisitionException("교착", new SQLException("교착", "40P01"), null));
        when(members.lockRowById(MEMBER_ID)).thenThrow(failure);

        assertThatThrownBy(() -> members.lockById(MEMBER_ID)).isSameAs(failure);
        assertThat(output.getAll()).doesNotContain(LOG_LINE);
    }

    @Test
    void 취소된_쿼리도_바꾸지_않는다() {
        var failure = new QueryTimeoutException("쿼리 취소");
        when(members.lockRowById(MEMBER_ID)).thenThrow(failure);

        assertThatThrownBy(() -> members.lockById(MEMBER_ID)).isSameAs(failure);
    }
}
