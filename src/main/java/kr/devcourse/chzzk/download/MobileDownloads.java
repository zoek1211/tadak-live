package kr.devcourse.chzzk.download;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 휴대폰 앱 받는 주소. 아직 출시하지 않은 앱은 주소를 비워 두고, 출시한 날 설정(chzzk.mobile.ios-url)만 채우면
 * 코드를 고치지 않고 /download 의 안내가 받기 링크로 바뀐다(#89).
 */
@Component
public class MobileDownloads {

    private final String iosUrl;

    MobileDownloads(@Value("${chzzk.mobile.ios-url}") String iosUrl) {
        // 환경변수에 공백만 들어와도 "아직 없음"으로 보게 앞뒤 공백을 뗀다
        this.iosUrl = iosUrl.strip();
    }

    /** App Store 주소. 출시 전에는 null 이 아니라 빈 문자열이라, 화면은 {@link #iosAvailable()} 로 먼저 확인한다. */
    public String iosUrl() {
        return iosUrl;
    }

    /** iPhone 앱을 받을 수 있는지(주소가 설정됐는지). */
    public boolean iosAvailable() {
        return !iosUrl.isEmpty();
    }
}
