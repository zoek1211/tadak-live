package kr.devcourse.chzzk.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import kr.devcourse.chzzk.member.AccountDeletionService;
import kr.devcourse.chzzk.member.MemberDeleting;
import kr.devcourse.chzzk.member.MemberService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.context.event.EventListener;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * 신고당한 회원이 탈퇴하는 동안 운영자가 그 회원을 정지할 때의 잠금 순서(#127). 탈퇴는 회원 행을 잠근 뒤 그 회원의 신고를 잠근다.
 * 정지가 반대로(신고 → 회원) 잠그면 서로를 기다리는 교착이 되어 한쪽이 500 으로 끝난다. 둘 다 회원 행을 먼저 잠가야 한다.
 */
@SpringBootTest
@Import(ReportSuspendDeletionDeadlockTest.PausingListener.class)
class ReportSuspendDeletionDeadlockTest {

    @TempDir
    static Path dataDir;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("chzzk.data-dir", dataDir::toString);
    }

    /** 탈퇴가 회원 행을 잠근 뒤, 다른 정리(신고 닫기 포함)를 시작하기 전에 멈춰 둔다. */
    @TestConfiguration
    static class PausingListener {

        static final CountDownLatch MEMBER_LOCKED = new CountDownLatch(1);
        static final CountDownLatch RESUME = new CountDownLatch(1);

        @EventListener
        @Order(Ordered.HIGHEST_PRECEDENCE)
        void onMemberDeleting(MemberDeleting event) throws InterruptedException {
            MEMBER_LOCKED.countDown();
            RESUME.await(10, TimeUnit.SECONDS);
        }
    }

    @Autowired
    ReportService service;
    @Autowired
    ReportRepository repository;
    @Autowired
    MemberService members;
    @Autowired
    AccountDeletionService accountDeletion;

    @Test
    void 탈퇴_중인_회원을_정지하려_하면_교착_없이_기다렸다가_이미_처리함으로_끝난다() throws Exception {
        Long memberId = members.signUp("deadlock1x", "password1", "신고당한이", true).getId();
        // 신고자는 다른 회원이어야 한다: 탈퇴하는 회원이 한 신고는 탈퇴 때 지워진다
        Long reportId = repository.saveAndFlush(
                new Report(memberId + 1, ReportTargetType.MEMBER, memberId, ReportReason.HATE, null)).getId();
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<?> deletion = pool.submit(() -> accountDeletion.execute(memberId));
            assertThat(PausingListener.MEMBER_LOCKED.await(5, TimeUnit.SECONDS)).isTrue();
            Future<?> suspension = pool.submit(() -> service.suspendMember(reportId));
            // 정지가 첫 잠금에 닿을 시간을 준다. H2 의 잠금 대기 한도(2초)보다 짧아야 한다
            Thread.sleep(500);
            PausingListener.RESUME.countDown();

            deletion.get(5, TimeUnit.SECONDS);
            // 탈퇴가 그 회원의 신고를 닫았으므로 정지할 신고가 없다
            assertThatThrownBy(() -> suspension.get(5, TimeUnit.SECONDS))
                    .isInstanceOf(ExecutionException.class).hasCauseInstanceOf(ReportNotFoundException.class);
        } finally {
            PausingListener.RESUME.countDown();
            pool.shutdownNow();
        }
        assertThat(members.findById(memberId).orElseThrow().isDeleted()).isTrue();
        assertThat(repository.findById(reportId).orElseThrow().getStatus()).isEqualTo(ReportStatus.TARGET_GONE);
    }
}
