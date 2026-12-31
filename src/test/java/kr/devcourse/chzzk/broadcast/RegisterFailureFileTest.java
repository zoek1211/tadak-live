package kr.devcourse.chzzk.broadcast;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import jakarta.persistence.EntityManager;
import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import kr.devcourse.chzzk.member.MemberService;
import kr.devcourse.chzzk.moderation.BannedWords;
import kr.devcourse.chzzk.video.VideoStorage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionSystemException;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 녹화방송 등록이 실패했을 때 먼저 보관한 영상 파일을 지우는지(#127 리뷰). 파일은 트랜잭션 전에 디스크에 저장되므로 롤백으로 사라지지 않는다.
 * 잠금 대기 초과나 커밋 도중 끊긴 연결은 실제 DB 로 원하는 순간에 만들기 어려워, DB 쪽만 가짜로 바꾸고 파일은 실제 디렉터리에 둔다.
 */
class RegisterFailureFileTest {

    private static final Long MEMBER_ID = 1L;

    @TempDir
    Path videoDir;

    final RecordedBroadcastRepository repository = mock(RecordedBroadcastRepository.class);
    final MemberService members = mock(MemberService.class);
    final PlatformTransactionManager transactionManager = mock(PlatformTransactionManager.class);
    RecordedBroadcastService service;

    @BeforeEach
    void setUp() {
        service = new RecordedBroadcastService(repository, new VideoStorage(videoDir), mock(EntityManager.class),
                mock(ApplicationEventPublisher.class), mock(BannedWords.class), members,
                new TransactionTemplate(transactionManager));
    }

    @Test
    void 회원_행_잠금을_기다리다_실패하면_파일을_남기지_않는다() throws Exception {
        var failure = new PessimisticLockingFailureException("잠금 대기 초과");
        doThrow(failure).when(members).requireActive(MEMBER_ID);

        assertThatThrownBy(this::registerUpload).isSameAs(failure);
        assertThat(storedFiles()).isZero();
    }

    @Test
    void 저장이_실패하면_파일을_남기지_않는다() throws Exception {
        var failure = new DataIntegrityViolationException("저장 실패");
        // 저장 방식(save, saveAndFlush)과 무관하게 실패하도록 둘 다 막는다
        when(repository.save(any())).thenThrow(failure);
        when(repository.saveAndFlush(any())).thenThrow(failure);

        assertThatThrownBy(this::registerUpload).isSameAs(failure);
        assertThat(storedFiles()).isZero();
    }

    @Test
    void 트랜잭션을_시작하지_못하면_파일을_남기지_않는다() throws Exception {
        var failure = new CannotCreateTransactionException("DB 연결 실패");
        when(transactionManager.getTransaction(any())).thenThrow(failure);

        assertThatThrownBy(this::registerUpload).isSameAs(failure);
        assertThat(storedFiles()).isZero();
    }

    @Test
    void 커밋_도중_실패하면_저장됐을_수도_있으므로_파일을_남긴다() throws Exception {
        var failure = new TransactionSystemException("커밋 응답을 받기 전에 연결이 끊김");
        doThrow(failure).when(transactionManager).commit(any());

        assertThatThrownBy(this::registerUpload).isSameAs(failure);
        assertThat(storedFiles()).isOne();
    }

    private void registerUpload() throws Exception {
        service.register(MEMBER_ID, "방송", null,
                new RecordedBroadcastService.Upload(new ByteArrayInputStream(new byte[] {1, 2, 3}), "video.mp4"));
    }

    private long storedFiles() throws Exception {
        try (var files = Files.list(videoDir)) {
            return files.count();
        }
    }
}
