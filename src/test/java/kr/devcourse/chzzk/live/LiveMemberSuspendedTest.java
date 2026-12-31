package kr.devcourse.chzzk.live;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import kr.devcourse.chzzk.member.MemberService;
import kr.devcourse.chzzk.member.MemberSuspended;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.event.EventListener;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 이용이 정지될 때 방송 중이던 라이브의 종료 알림(SPEC-ugc-moderation.md 가정 7). 탈퇴 테스트(LiveMemberDeletingTest)와 같은 방식의
 * 기록기(시청자 알림처럼 커밋 뒤에 받는다)로, 정지가 커밋되면 알림이 나가고 되돌려지면 나가지 않음을 확인한다. 탈퇴와 달리 라이브를 지우지는 않는다.
 */
@SpringBootTest
@Import({LiveMemberSuspendedTest.EndedRecorder.class, LiveMemberSuspendedTest.SuspendedRecorder.class})
class LiveMemberSuspendedTest {

    private static final AtomicInteger SEQ = new AtomicInteger();

    @TempDir
    static Path dataDir;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("chzzk.data-dir", dataDir::toString);
    }

    /**
     * 커밋 뒤에 전달된 종료 알림을 모은다. 탈퇴 테스트의 기록기를 같이 쓰지 않고 따로 둔다: 기록 목록이 static 이라 두 테스트 클래스가
     * 나눠 쓰면, 서로 다른 DB 에서 같은 번호로 만들어진 라이브의 알림이 섞여 상대 테스트의 "알림이 없다"는 단언을 깨뜨린다.
     */
    @TestConfiguration
    static class EndedRecorder {

        static final List<Long> ENDED = new CopyOnWriteArrayList<>();

        @TransactionalEventListener(fallbackExecution = true)
        void onLiveEnded(LiveEnded ended) {
            ENDED.add(ended.liveId());
        }
    }

    /** 정지 이벤트가 몇 번 나갔는지 센다(라이브 모듈의 리스너와 같은 동기 {@code @EventListener}). */
    @TestConfiguration
    static class SuspendedRecorder {

        static final List<Long> SUSPENDED = new CopyOnWriteArrayList<>();

        @EventListener
        void onMemberSuspended(MemberSuspended suspended) {
            SUSPENDED.add(suspended.memberId());
        }
    }

    @Autowired
    MemberService members;
    @Autowired
    LiveBroadcastService lives;
    @Autowired
    LiveBroadcastRepository repository;
    @Autowired
    PlatformTransactionManager transactionManager;

    Long memberId;
    Long liveId;

    @BeforeEach
    void setUp() {
        memberId = members.signUp("livesus" + SEQ.incrementAndGet() + "x", "password1", "라이브정지", true).getId();
        liveId = lives.start("라이브", memberId).id();
    }

    @Test
    void 정지하면_방송_중이던_라이브를_종료_알림과_함께_끝내고_지우지는_않는다() {
        assertThat(members.suspend(memberId)).isTrue();

        assertThat(EndedRecorder.ENDED).contains(liveId);
        assertThat(lives.find(liveId)).hasValueSatisfying(live -> assertThat(live.isOnAir()).isFalse());
    }

    @Test
    void 이미_정지된_회원을_다시_정지하면_처음_정지한_시각은_그대로이고_그_사이_남은_방송을_끝낸다() {
        members.suspend(memberId);
        var firstSuspendedAt = members.findById(memberId).orElseThrow().getSuspendedAt();
        // 정지 때의 정리를 피한 방송을 흉내 낸다(예: 행 잠금이 없던 때(#127 이전)에 남은 것). 서비스는 정지된 회원의 시작을 거절하므로 직접 저장한다
        Long leftoverLiveId = repository.save(new LiveBroadcast("정지 뒤에 남은 라이브",
                members.findById(memberId).orElseThrow())).getId();

        assertThat(members.suspend(memberId)).isTrue();

        assertThat(members.findById(memberId).orElseThrow().getSuspendedAt()).isEqualTo(firstSuspendedAt);
        // 이벤트를 다시 내므로 운영자가 정지를 한 번 더 누르면 남은 방송이 끝난다
        assertThat(SuspendedRecorder.SUSPENDED).filteredOn(memberId::equals).hasSize(2);
        assertThat(lives.find(leftoverLiveId)).hasValueSatisfying(live -> assertThat(live.isOnAir()).isFalse());
        assertThat(EndedRecorder.ENDED).contains(leftoverLiveId);
    }

    @Test
    void 정지가_되돌려지면_종료_알림이_나가지_않고_라이브는_방송_중으로_남는다() {
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            members.suspend(memberId);
            // 정지 도중 실패한 것과 같다: 같은 트랜잭션의 라이브 종료도 되돌려진다
            status.setRollbackOnly();
        });

        assertThat(EndedRecorder.ENDED).doesNotContain(liveId);
        assertThat(lives.find(liveId)).hasValueSatisfying(live -> assertThat(live.isOnAir()).isTrue());
        assertThat(members.findById(memberId).orElseThrow().isSuspended()).isFalse();
    }

    @Test
    void 없는_회원은_정지되지_않는다() {
        assertThat(members.suspend(987_654L)).isFalse();
    }
}
