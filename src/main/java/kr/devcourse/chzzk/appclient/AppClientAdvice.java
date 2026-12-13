package kr.devcourse.chzzk.appclient;

import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestHeader;

/**
 * 모든 화면(오류 화면 포함)의 템플릿이 앱 안에서 열렸는지 알 수 있게, User-Agent 의 앱 표시를 모델 `appClient` 에 싣는다.
 * 보통 브라우저면 null. 화면 표시에만 쓴다(SecurityConfig 등 보안 판단에는 쓰지 않는다).
 */
@ControllerAdvice
class AppClientAdvice {

    @ModelAttribute("appClient")
    AppClient appClient(@RequestHeader(value = HttpHeaders.USER_AGENT, required = false) String userAgent) {
        return AppClient.fromUserAgent(userAgent);
    }
}
