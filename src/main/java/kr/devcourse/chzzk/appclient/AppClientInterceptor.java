package kr.devcourse.chzzk.appclient;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * 모든 화면(오류 화면 포함)의 템플릿이 앱 안에서 열렸는지 알 수 있게, User-Agent 의 앱 표시를 요청 속성 `appClient` 에 싣는다
 * (템플릿은 `${appClient}` 로 읽는다). 보통 브라우저면 null. 화면 표시에만 쓴다(SecurityConfig 등 보안 판단에는 쓰지 않는다).
 *
 * <p>{@code @ControllerAdvice} 의 {@code @ModelAttribute} 로 하지 않는 이유: 그 값은 {@code @ExceptionHandler} 가 그리는 화면
 * (거절된 댓글·신고·가입)에 실리지 않는다. 창이 하나인 앱에서는 그 화면에 막대가 없어 돌아갈 길이 사라진다(#117).
 */
@Component
class AppClientInterceptor implements HandlerInterceptor, WebMvcConfigurer {

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this);
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        request.setAttribute("appClient", AppClient.fromUserAgent(request.getHeader(HttpHeaders.USER_AGENT)));
        // POST 의 결과로 그린 화면의 주소는 브라우저가 GET 으로 다시 열 수 없다(405). "브라우저로 열기"가 이 값을 본다
        request.setAttribute("reopenable", HttpMethod.GET.matches(request.getMethod()));
        return true;
    }
}
