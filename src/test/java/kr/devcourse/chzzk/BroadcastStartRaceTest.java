package kr.devcourse.chzzk;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import kr.devcourse.chzzk.broadcast.RecordedBroadcastService;
import kr.devcourse.chzzk.live.LiveBroadcastService;
import kr.devcourse.chzzk.member.AccountDeletionService;
import kr.devcourse.chzzk.member.MemberService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.WebApplicationContext;

/**
 * 탈퇴·정지와 방송 만들기(라이브 시작, 녹화방송 등록)가 겹칠 때(#127). 세션 필터는 요청이 시작될 때 한 번만 회원 상태를 보므로,
 * 필터를 지난 요청이 탈퇴·정지 뒤에 방송을 남길 수 있었다. 이제 둘은 회원 행 잠금에서 순서대로 실행된다.
 *
 * <p>먼저 온 쪽을 열린 트랜잭션 안에 붙잡아 "커밋하기 직전"을 만든다(ReportConcurrentHandlingTest 와 같은 방식). 이때 필터는
 * 아직 커밋되지 않은 탈퇴를 보지 못하므로 요청을 통과시킨다: 실제 경쟁과 같은 상황이다.
 */
@SpringBootTest
class BroadcastStartRaceTest {

    private static final AtomicInteger SEQ = new AtomicInteger();

    @TempDir
    static Path dataDir;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("chzzk.data-dir", dataDir::toString);
    }

    @Autowired
    WebApplicationContext context;
    @Autowired
    MemberService members;
    @Autowired
    AccountDeletionService accountDeletion;
    @Autowired
    LiveBroadcastService lives;
    @Autowired
    RecordedBroadcastService recordedBroadcasts;
    @Autowired
    PlatformTransactionManager transactionManager;

    final ExecutorService pool = Executors.newFixedThreadPool(2);
    MockMvc mvc;
    MockHttpSession session;
    Long memberId;

    @BeforeEach
    void setUp() throws Exception {
        mvc = TestWeb.mvc(context);
        String loginId = "race" + SEQ.incrementAndGet() + "x";
        session = AccountDeletionWebTest.signUp(mvc, loginId, "경쟁회원");
        memberId = members.findByLoginId(loginId).orElseThrow().getId();
    }

    @AfterEach
    void tearDown() {
        pool.shutdownNow();
    }

    @Test
    void 탈퇴가_커밋되기_직전에_온_라이브_시작은_기다렸다가_401로_거절된다() throws Exception {
        MockHttpServletResponse response = whileUncommitted(() -> accountDeletion.execute(memberId), () -> send(startLive()));

        assertThat(response.getStatus()).isEqualTo(401);
        assertNoLiveLeft();
    }

    @Test
    void 정지가_커밋되기_직전에_온_라이브_시작은_기다렸다가_401로_거절된다() throws Exception {
        MockHttpServletResponse response = whileUncommitted(() -> members.suspend(memberId), () -> send(startLive()));

        assertThat(response.getStatus()).isEqualTo(401);
        assertNoLiveLeft();
    }

    @Test
    void 탈퇴가_커밋되기_직전에_온_녹화방송_등록은_로그인_화면으로_보내고_올린_파일도_남기지_않는다() throws Exception {
        long filesBefore = storedFiles();

        MockHttpServletResponse response = whileUncommitted(() -> accountDeletion.execute(memberId), () -> send(registerUpload()));

        assertThat(response.getStatus()).isEqualTo(302);
        assertThat(response.getRedirectedUrl()).isEqualTo("/login");
        assertNoRecordedLeft();
        assertThat(storedFiles()).as("거절된 등록의 영상 파일").isEqualTo(filesBefore);
    }

    @Test
    void 정지가_커밋되기_직전에_온_녹화방송_등록은_로그인_화면으로_보낸다() throws Exception {
        MockHttpServletResponse response = whileUncommitted(() -> members.suspend(memberId), () -> send(registerUpload()));

        assertThat(response.getStatus()).isEqualTo(302);
        assertThat(response.getRedirectedUrl()).isEqualTo("/login");
        assertNoRecordedLeft();
    }

    @Test
    void 라이브_시작이_먼저면_탈퇴가_기다렸다가_그_라이브까지_지운다() throws Exception {
        whileUncommitted(() -> lives.start("먼저 시작한 라이브", memberId), () -> {
            accountDeletion.execute(memberId);
            return null;
        });

        assertNoLiveLeft();
    }

    @Test
    void 라이브_시작이_먼저면_정지가_기다렸다가_그_라이브까지_끝낸다() throws Exception {
        whileUncommitted(() -> lives.start("먼저 시작한 라이브", memberId), () -> members.suspend(memberId));

        assertThat(lives.endedPageOf(memberId, 0).getContent()).hasSize(1);
        assertThat(lives.onAirList()).noneMatch(live -> live.isOwnedBy(memberId));
    }

    @Test
    void 녹화방송_등록이_먼저면_탈퇴가_기다렸다가_그_방송까지_지운다() throws Exception {
        whileUncommitted(() -> register("먼저 등록한 방송"), () -> {
            accountDeletion.execute(memberId);
            return null;
        });

        assertNoRecordedLeft();
    }

    @Test
    void 같은_회원이_동시에_라이브를_두_번_시작하면_하나만_시작된다() throws Exception {
        MockHttpServletResponse second = whileUncommitted(() -> lives.start("첫 라이브", memberId), () -> send(startLive()));

        assertThat(second.getStatus()).isEqualTo(409);
        assertThat(lives.onAirList()).filteredOn(live -> live.isOwnedBy(memberId)).hasSize(1);
    }

    /**
     * first 를 실행하고 아직 커밋하지 않은 동안 second 를 다른 스레드에서 시작한다. second 가 기다리는지 확인한 뒤 first 를 커밋시키고
     * second 의 결과를 돌려준다.
     */
    private <T> T whileUncommitted(Runnable first, Callable<T> second) throws Exception {
        CountDownLatch firstDone = new CountDownLatch(1);
        CountDownLatch letFirstCommit = new CountDownLatch(1);
        try {
            Future<?> holding = pool.submit(() -> new TransactionTemplate(transactionManager).executeWithoutResult(tx -> {
                first.run();
                firstDone.countDown();
                await(letFirstCommit);
            }));
            if (!firstDone.await(5, TimeUnit.SECONDS)) {
                holding.get(1, TimeUnit.SECONDS); // 먼저 온 쪽이 실패했다면 그 예외를 그대로 보여 준다
            }
            Future<T> waiting = pool.submit(second);
            // 두 번째가 잠금에 닿을 시간. 모자라도 결과는 같아 느린 기계에서 거짓 실패는 나지 않는다. H2 의 잠금 대기 한도(2초)보다 짧아야 한다
            Thread.sleep(500);
            assertThat(waiting.isDone()).as("나중에 온 쪽은 먼저 온 쪽이 커밋할 때까지 끝나지 않는다").isFalse();
            letFirstCommit.countDown();
            holding.get(5, TimeUnit.SECONDS);
            return waiting.get(5, TimeUnit.SECONDS);
        } finally {
            letFirstCommit.countDown();
        }
    }

    private static void await(CountDownLatch latch) {
        try {
            if (!latch.await(10, TimeUnit.SECONDS)) {
                throw new IllegalStateException("먼저 온 쪽을 풀어 주는 신호가 오지 않았습니다");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    private MockHttpServletResponse send(RequestBuilder request) throws Exception {
        return mvc.perform(request).andReturn().getResponse();
    }

    private RequestBuilder startLive() {
        return post("/live").session(session).contentType(MediaType.APPLICATION_JSON).content("{\"title\":\"늦은 라이브\"}");
    }

    private RequestBuilder registerUpload() {
        return multipart("/broadcasts")
                .file(new MockMultipartFile("videoFile", "late.mp4", "video/mp4", new byte[] {1, 2, 3}))
                .param("title", "늦은 방송").session(session);
    }

    private void register(String title) {
        try {
            recordedBroadcasts.register(memberId, title, "https://example.com/v.mp4", null);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private void assertNoLiveLeft() {
        assertThat(lives.list()).noneMatch(live -> live.isOwnedBy(memberId));
    }

    private void assertNoRecordedLeft() {
        assertThat(recordedBroadcasts.list()).noneMatch(broadcast -> broadcast.isOwnedBy(memberId));
    }

    /** 데이터 디렉터리에 보관된 영상 파일 수(DB 파일은 이름이 달라 세지 않는다). */
    private static long storedFiles() throws Exception {
        try (var files = Files.walk(dataDir)) {
            return files.filter(file -> file.toString().endsWith(".mp4")).count();
        }
    }
}
