package kr.devcourse.chzzk.download;

import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 휴대폰 앱 받는 주소. 아직 출시하지 않은 앱은 주소를 비워 두고, 출시한 날 설정(chzzk.mobile.ios-url)만 채우면
 * 코드를 고치지 않고 /download 의 안내가 받기 링크로 바뀐다(#89).
 */
@Component
public class MobileDownloads {

    /** https 와 App Store 호스트, 앱 번호까지 있어야 한다. 쿼리(?mt=8 등)는 App Store 가 붙이기도 해서 허용한다. */
    private static final Pattern APP_STORE_URL = Pattern.compile("https://apps\\.apple\\.com/\\S*id\\d+(\\?\\S*)?");

    private final String iosUrl;

    MobileDownloads(@Value("${chzzk.mobile.ios-url}") String iosUrl) {
        // 환경변수에 공백만 들어와도 "아직 없음"으로 보게 앞뒤 공백을 뗀다
        this.iosUrl = iosUrl.strip();
        // 틀린 주소는 버튼이 멀쩡해 보여 누른 사람만 안다. 기동을 실패시키면 배포가 되돌려져 오타가 공개되지 않는다
        if (iosAvailable() && !APP_STORE_URL.matcher(this.iosUrl).matches()) {
            throw new IllegalStateException(
                    "chzzk.mobile.ios-url 은 비우거나 https://apps.apple.com/…/id<숫자> 형식이어야 합니다: " + this.iosUrl);
        }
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
