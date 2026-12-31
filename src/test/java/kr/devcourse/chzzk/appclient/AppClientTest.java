package kr.devcourse.chzzk.appclient;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

/** User-Agent 의 앱 표시 읽기. 형식의 기준은 SPEC-mobile-app.md 가정 9: `TadakLiveApp \((ios|android)\)`, 대소문자 구분. */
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

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {
            IOS_WEBVIEW,                          // 앱 표시 없는 보통 브라우저
            "Mozilla/5.0 tadakliveapp (ios)",     // 대소문자가 다르면 표시가 아니다
            "Mozilla/5.0 TadakLiveApp (IOS)",
            "Mozilla/5.0 TadakLiveApp (windows)", // 모르는 플랫폼
            "Mozilla/5.0 TadakLiveApp(ios)",      // 공백이 빠진 형식
    })
    void 앱_표시가_아니면_브라우저다(String userAgent) {
        assertThat(AppClient.fromUserAgent(userAgent)).isNull();
    }

    @Test
    void iOS_만_앱_목록으로_막대를_쓴다() {
        // Android 는 시스템 뒤로 가기 버튼이 웹뷰 기록을 되돌린다(스펙 가정 6)
        assertThat(AppClient.IOS.isIos()).isTrue();
        assertThat(AppClient.ANDROID.isIos()).isFalse();
    }

    @Test
    void 모르는_플랫폼이라도_앱_표시의_앞부분이_있으면_앱이다() {
        // 로그인 유지(ADR 0006)는 어느 앱인지가 아니라 앱인지만 본다: 새 플랫폼 표시가 생겨도 고치지 않게
        assertThat(AppClient.isApp("Mozilla/5.0 TadakLiveApp (macos)")).isTrue();
        assertThat(AppClient.isApp("Mozilla/5.0 TadakLiveApp (ios)")).isTrue();
        assertThat(AppClient.isApp(IOS_WEBVIEW)).isFalse();
        assertThat(AppClient.isApp(null)).isFalse();
    }
}
