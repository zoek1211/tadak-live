package kr.devcourse.chzzk.member;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * 모든 화면의 머리글이 로그인 상태를 그릴 수 있게 현재 회원을 요청 속성 `currentMember` 에 싣는다(비로그인이면 없음).
 * 템플릿은 `${currentMember}` 로 읽는다.
 *
 * <p>{@code @ModelAttribute} 로 하지 않는 이유: 그 값은 {@code @ExceptionHandler} 가 그리는 화면에 실리지 않아,
 * 로그인한 회원에게도 머리글이 비로그인으로 보인다(#190, AppClientInterceptor 와 같은 이유).
 */
@Component
class CurrentMemberInterceptor implements HandlerInterceptor, WebMvcConfigurer {

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this);
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        request.setAttribute("currentMember", MemberPrincipal.current());
        return true;
    }
}
