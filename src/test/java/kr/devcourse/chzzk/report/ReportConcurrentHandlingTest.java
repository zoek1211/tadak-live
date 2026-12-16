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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 같은 대상의 신고를 거의 동시에 두 번 처리할 때(운영자가 버튼을 두 번 누르거나, 같은 대상의 다른 신고를 동시에 처리).
 * 첫 처리가 아직 커밋하지 않은 동안 두 번째 처리가 들어오면, 두 번째는 잠금에서 기다렸다가 "이미 처리함"으로 끝나야 한다.
 * 잠금이 없으면 두 번째도 열린 신고를 보고 그대로 처리해 버린다(check-then-act 경쟁).
 *
 * <p>웹 요청으로는 "첫 처리가 커밋하기 직전"을 만들 수 없어, 첫 처리를 열린 트랜잭션 안에 붙잡아 둔다.
 * 처리 메서드가 패키지 전용이라 같은 패키지에 둔다.
 */
@SpringBootTest
class ReportConcurrentHandlingTest {

    @TempDir
    static Path dataDir;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("chzzk.data-dir", dataDir::toString);
    }

    @Autowired
    ReportService service;
    @Autowired
    ReportRepository repository;
    @Autowired
    PlatformTransactionManager transactionManager;

    @Test
    void 첫_처리가_끝나기_전에_온_같은_대상의_두_번째_처리는_기다렸다가_이미_처리함으로_끝난다() throws Exception {
        // 같은 대상(없는 댓글 4242)을 두 회원이 신고했다. 대상이 없어도 처리 흐름(잠금 → 닫기)은 같다
        Long first = repository.saveAndFlush(new Report(1L, ReportTargetType.COMMENT, 4242L, ReportReason.SPAM, null)).getId();
        Long second = repository.saveAndFlush(new Report(2L, ReportTargetType.COMMENT, 4242L, ReportReason.HATE, null)).getId();
        CountDownLatch firstHandled = new CountDownLatch(1);
        CountDownLatch letFirstCommit = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            // 첫 처리: 신고를 닫았지만 아직 커밋하지 않은 상태로 멈춰 둔다
            Future<?> firstHandling = pool.submit(() -> new TransactionTemplate(transactionManager).executeWithoutResult(tx -> {
                service.dismiss(first);
                firstHandled.countDown();
                await(letFirstCommit);
            }));
            assertThat(firstHandled.await(5, TimeUnit.SECONDS)).isTrue();

            // 두 번째 처리: 같은 대상의 다른 신고. 첫 처리가 잡은 잠금에서 기다린다
            Future<?> secondHandling = pool.submit(() -> service.dismiss(second));
            // 두 번째가 잠금에 닿을 시간을 준 뒤 첫 처리를 커밋시킨다.
            // 이 시간이 모자라 두 번째가 커밋 뒤에 시작해도 결과(이미 처리함)는 같으므로, 느린 기계에서 거짓 실패는 나지 않는다
            Thread.sleep(300);
            assertThat(secondHandling.isDone()).as("두 번째 처리는 첫 처리가 커밋할 때까지 끝나지 않는다").isFalse();
            letFirstCommit.countDown();
            firstHandling.get(5, TimeUnit.SECONDS);

            assertThatThrownBy(() -> secondHandling.get(5, TimeUnit.SECONDS))
                    .isInstanceOf(ExecutionException.class).hasCauseInstanceOf(ReportNotFoundException.class);
        } finally {
            letFirstCommit.countDown();
            pool.shutdownNow();
        }
        // 첫 처리가 같은 대상의 신고를 함께 닫았다
        assertThat(repository.findById(second).orElseThrow().getStatus()).isEqualTo(ReportStatus.TARGET_GONE);
    }

    private static void await(CountDownLatch latch) {
        try {
            if (!latch.await(10, TimeUnit.SECONDS)) {
                throw new IllegalStateException("첫 처리를 풀어 주는 신호가 오지 않았습니다");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}
