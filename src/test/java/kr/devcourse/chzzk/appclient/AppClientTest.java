package kr.devcourse.chzzk.appclient;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

/** User-Agent 의 앱 표시 읽기. 형식의 기준은 SPEC-mobile-app.md 가정 9: `TadakLiveApp \((ios|android|macos|windows)\)`, 대소문자 구분. */
class AppClientTest {

    static final String IOS_WEBVIEW =
            "Mozilla/5.0 (iPhone; CPU iPhone OS 18_7 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Mobile/15E148";

    @Test
    void iOS_앱_표시를_읽는다() {
        assertThat(AppClient.fromUserAgent(IOS_WEBVIEW + " TadakLiveApp (ios)")).isEqualTo(AppClient.IOS);
    }

    @Test
    void Android_앱_표시를_읽는다() {
        assertThat(AppClient.fromUserAgent("Mozilla/5.0 (Linux; Android 15) TadakLiveApp (android)"))
                .isEqualTo(AppClient.ANDROID);
    }

    @Test
    void 데스크톱_앱_표시를_macOS_와_Windows_로_나눠_읽는다() {
        // 두 플랫폼은 앱 로컬 화면의 주소가 달라서 서버가 나눠 알아야 한다(#117)
        assertThat(AppClient.fromUserAgent("Mozilla/5.0 (Macintosh) TadakLiveApp (macos)")).isEqualTo(AppClient.MACOS);
        assertThat(AppClient.fromUserAgent("Mozilla/5.0 (Windows NT 10.0) TadakLiveApp (windows)"))
                .isEqualTo(AppClient.WINDOWS);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {
            IOS_WEBVIEW,                          // 앱 표시 없는 보통 브라우저
            "Mozilla/5.0 tadakliveapp (ios)",     // 대소문자가 다르면 표시가 아니다
            "Mozilla/5.0 TadakLiveApp (IOS)",
            "Mozilla/5.0 TadakLiveApp (desktop)", // 모르는 플랫폼
            "Mozilla/5.0 TadakLiveApp (linux)",
            "Mozilla/5.0 TadakLiveApp(ios)",      // 공백이 빠진 형식
    })
    void 앱_표시가_아니면_브라우저다(String userAgent) {
        assertThat(AppClient.fromUserAgent(userAgent)).isNull();
    }

    @Test
    void 모르는_플랫폼이라도_앱_표시의_앞부분이_있으면_앱이다() {
        // 로그인 유지(ADR 0006)는 어느 앱인지가 아니라 앱인지만 본다: 새 플랫폼 표시가 생겨도 고치지 않게
        assertThat(AppClient.isApp("Mozilla/5.0 TadakLiveApp (macos)")).isTrue();
        assertThat(AppClient.isApp("Mozilla/5.0 TadakLiveApp (visionos)")).isTrue();
        assertThat(AppClient.isApp("Mozilla/5.0 TadakLiveApp (ios)")).isTrue();
        assertThat(AppClient.isApp(IOS_WEBVIEW)).isFalse();
        assertThat(AppClient.isApp(null)).isFalse();
    }

    @Test
    void 앱_목록의_주소는_플랫폼마다_다르다() {
        assertThat(AppClient.IOS.getHomeUrl()).isEqualTo("tauri://localhost/");
        assertThat(AppClient.MACOS.getHomeUrl()).isEqualTo("tauri://localhost/");
        assertThat(AppClient.WINDOWS.getHomeUrl()).isEqualTo("http://tauri.localhost/");
        // Android 는 시스템 뒤로 가기 버튼이 웹뷰 기록을 되돌려 막대가 필요 없다(스펙 가정 6)
        assertThat(AppClient.ANDROID.getHomeUrl()).isNull();
    }

    @Test
    void 데스크톱_앱은_macOS_와_Windows_둘이다() {
        assertThat(AppClient.values()).filteredOn(AppClient::isDesktop)
                .containsExactlyInAnyOrder(AppClient.MACOS, AppClient.WINDOWS);
    }
}
