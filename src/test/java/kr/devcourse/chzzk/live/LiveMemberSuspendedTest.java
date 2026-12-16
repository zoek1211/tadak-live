package kr.devcourse.chzzk.live;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;
import kr.devcourse.chzzk.live.LiveMemberDeletingTest.EndedRecorder;
import kr.devcourse.chzzk.member.MemberService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 이용이 정지될 때 방송 중이던 라이브의 종료 알림(SPEC-ugc-moderation.md 가정 7). 탈퇴 때와 같은 기록기(EndedRecorder: 시청자 알림과 같이
 * 커밋 뒤에 받는다)로, 정지가 커밋되면 알림이 나가고 되돌려지면 나가지 않음을 확인한다. 탈퇴와 달리 라이브를 지우지는 않는다.
 */
@SpringBootTest
@Import(EndedRecorder.class)
class LiveMemberSuspendedTest {

    private static final AtomicInteger SEQ = new AtomicInteger();

    @TempDir
    static Path dataDir;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("chzzk.data-dir", dataDir::toString);
    }

    @Autowired
    MemberService members;
    @Autowired
    LiveBroadcastService lives;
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
    void 이미_정지된_회원을_다시_정지해도_처음_정지한_시각이_그대로다() {
        members.suspend(memberId);
        var firstSuspendedAt = members.findById(memberId).orElseThrow().getSuspendedAt();

        assertThat(members.suspend(memberId)).isTrue();

        assertThat(members.findById(memberId).orElseThrow().getSuspendedAt()).isEqualTo(firstSuspendedAt);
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
