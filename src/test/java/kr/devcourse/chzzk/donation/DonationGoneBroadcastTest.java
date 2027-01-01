package kr.devcourse.chzzk.donation;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * 화면이 방송을 읽은 뒤 후원 가능 여부를 묻기 전에 방송이 지워진 경우. 웹으로는 그 짧은 틈을 만들 수 없어 없는 방송 번호로 바로 묻는다.
 * 오류가 아니라 "후원할 수 없음"이어야 한다.
 */
@SpringBootTest
class DonationGoneBroadcastTest {

    @TempDir
    static Path dataDir;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("chzzk.data-dir", dataDir::toString);
    }

    @Autowired
    DonationService donations;

    @ParameterizedTest
    @EnumSource(DonationKind.class)
    void 없는_방송에는_후원할_수_없다고_답한다(DonationKind kind) {
        assertThat(donations.canDonate(kind, 987_654L, 1L)).isFalse();
    }
}
