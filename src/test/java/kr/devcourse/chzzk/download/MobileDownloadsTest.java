package kr.devcourse.chzzk.download;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** App Store 주소 설정: 빈 값은 "출시 전"으로 받아들이고, 잘못 적은 값은 배포가 막히게 기동할 때 거절한다. */
class MobileDownloadsTest {

    @ParameterizedTest
    @ValueSource(strings = {"", "   "})
    void 비었거나_공백뿐이면_아직_받을_수_없다(String url) {
        assertThat(new MobileDownloads(url).iosAvailable()).isFalse();
    }

    @Test
    void App_Store_주소는_앞뒤_공백을_떼고_쓴다() {
        MobileDownloads mobile = new MobileDownloads(" https://apps.apple.com/kr/app/id0000000000 ");
        assertThat(mobile.iosAvailable()).isTrue();
        assertThat(mobile.iosUrl()).isEqualTo("https://apps.apple.com/kr/app/id0000000000");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "apps.apple.com/kr/app/id0000000000",          // https:// 를 빠뜨림: 브라우저가 우리 사이트 안의 주소로 읽는다
            "http://apps.apple.com/kr/app/id0000000000",
            "https://apps.apple.com.example.test/app/id0", // 앞부분만 같은 다른 호스트
            "https://testflight.apple.com/join/abc",
            "https://apps.apple.com",                      // 앱 경로가 없음
            "https://apps.apple.com/kr/app/id 0"})
    void App_Store_주소가_아니면_기동할_때_거절한다(String url) {
        assertThatThrownBy(() -> new MobileDownloads(url))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("chzzk.mobile.ios-url");
    }
}
