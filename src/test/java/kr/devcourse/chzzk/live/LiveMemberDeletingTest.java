package kr.devcourse.chzzk.live;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import kr.devcourse.chzzk.member.AccountDeletionService;
import kr.devcourse.chzzk.member.MemberService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 탈퇴할 때 방송 중이던 라이브의 종료 알림(SPEC-account-deletion.md 가정 7). LiveEnded 는 live 패키지 안의 이벤트라 같은 패키지에서 본다.
 * 시청자 알림(SignalingHandler.onLiveEnded)과 같은 방식({@code @TransactionalEventListener}, 커밋 뒤)으로 받는 기록기를 두고,
 * 탈퇴가 커밋되면 알림이 나가고 되돌려지면 나가지 않음을 확인한다.
 */
@SpringBootTest
@Import(LiveMemberDeletingTest.EndedRecorder.class)
class LiveMemberDeletingTest {

    private static final AtomicInteger SEQ = new AtomicInteger();

    @TempDir
    static Path dataDir;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("chzzk.data-dir", dataDir::toString);
    }

    /** 커밋 뒤에 전달된 종료 알림을 모은다. SignalingHandler 와 같은 설정이라 시청자에게 알림이 나가는 때와 같다. */
    @TestConfiguration
    static class EndedRecorder {

        static final List<Long> ENDED = new CopyOnWriteArrayList<>();

        @TransactionalEventListener(fallbackExecution = true)
        void onLiveEnded(LiveEnded ended) {
            ENDED.add(ended.liveId());
        }
    }

    @Autowired
    MemberService members;
    @Autowired
    LiveBroadcastService lives;
    @Autowired
    AccountDeletionService accountDeletion;
    @Autowired
    PlatformTransactionManager transactionManager;

    Long memberId;
    Long liveId;

    @BeforeEach
    void setUp() {
        memberId = members.signUp("livedel" + SEQ.incrementAndGet() + "x", "password1", "라이브탈퇴", true).getId();
        liveId = lives.start("라이브", memberId).id();
    }

    @Test
    void 탈퇴하면_방송_중이던_라이브를_종료_알림과_함께_끝내고_지운다() {
        accountDeletion.execute(memberId);

        assertThat(EndedRecorder.ENDED).contains(liveId);
        assertThat(lives.find(liveId)).isEmpty();
    }

    @Test
    void 탈퇴가_되돌려지면_종료_알림이_나가지_않고_라이브는_방송_중으로_남는다() {
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            accountDeletion.execute(memberId);
            // 탈퇴 도중 실패한 것과 같다: 같은 트랜잭션의 정리가 모두 되돌려진다
            status.setRollbackOnly();
        });

        assertThat(EndedRecorder.ENDED).doesNotContain(liveId);
        assertThat(lives.find(liveId)).hasValueSatisfying(live -> assertThat(live.isOnAir()).isTrue());
    }
}
