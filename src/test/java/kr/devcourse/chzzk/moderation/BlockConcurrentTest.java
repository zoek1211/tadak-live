package kr.devcourse.chzzk.moderation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.doReturn;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

/**
 * 거의 동시에 온 같은 차단 두 건: 둘 다 "아직 차단 안 함" 확인을 통과한 뒤 저장에서 하나가 유일 제약에 걸린다.
 * 그 요청도 오류 없이 "이미 차단됨"으로 끝나야 한다(같은 버튼을 두 번 누른 것이 500 이 되면 안 된다).
 *
 * <p>스레드 타이밍에 기대지 않으려고, 차단 행을 먼저 넣어 둔 뒤 저장소의 "이미 있나" 확인만 "없다"고 답하게 해 그 순간을 만든다.
 * 서비스는 스프링 빈을 그대로 쓴다: {@code BlockService.block} 에 누가 {@code @Transactional} 을 붙이면, 제약 위반을 잡아도
 * 바깥 트랜잭션이 되돌리기로 표시되어 커밋에서 예외가 나고 이 테스트가 실패한다. 같은 이유로 이 테스트에도 {@code @Transactional} 을 붙이지 않는다.
 */
@SpringBootTest
class BlockConcurrentTest {

    @TempDir
    static Path dataDir;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("chzzk.data-dir", dataDir::toString);
    }

    @Autowired
    BlockService service;
    @MockitoSpyBean
    MemberBlockRepository repository;

    @Test
    void 확인을_통과한_뒤_유일_제약에_걸린_차단도_오류_없이_한_건으로_끝난다() {
        repository.saveAndFlush(new MemberBlock(501L, 502L));
        // 다른 요청이 방금 저장했지만 이 요청의 확인은 그 전에 끝났다고 가정한다
        doReturn(false).when(repository).existsByBlockerIdAndBlockedId(501L, 502L);

        assertThatCode(() -> service.block(501L, 502L)).doesNotThrowAnyException();

        assertThat(service.blocksOf(501L)).hasSize(1);
    }
}
