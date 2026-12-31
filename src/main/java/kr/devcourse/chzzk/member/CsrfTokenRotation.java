package kr.devcourse.chzzk.member;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.stereotype.Component;

/**
 * 로그인을 직접 시작하거나 끝내는 코드가 CSRF 토큰을 바꾸는 한 길. POST /login 과 POST /logout 은 Spring Security 가 스스로 바꾸고,
 * 그 필터를 지나지 않는 곳(가입 직후 로그인, 탈퇴, 끊긴 세션 정리)은 모두 여기를 부른다.
 *
 * <p>바꾸는 이유는 둘이다. 로그인 전에 심어 둔 토큰을 로그인 뒤에 쓰지 못하게 하고, 뒤로 가기로 되살아난 옛 화면이
 * 토큰 쿠키가 바뀐 것으로 로그인이 바뀐 것을 안다(#187, fragments/layout.html 의 member-page-guard).
 * 로그인 유지로 같은 회원을 되살릴 때는 부르지 않는다(ADR 0006).
 */
@Component
class CsrfTokenRotation {

    private final CsrfTokenRepository tokens;
    /** SecurityConfig 의 csrf 설정과 같은 방식으로 토큰을 화면에 넘긴다. */
    private final CsrfTokenRequestAttributeHandler handler = new CsrfTokenRequestAttributeHandler();

    CsrfTokenRotation(CsrfTokenRepository tokens) {
        this.tokens = tokens;
    }

    /**
     * 쿠키의 토큰을 지우고, 이 요청이 화면을 그리면 새 토큰을 쓰게 한다. 지우기만 하면 이 요청이 그린 폼에 옛 토큰이 들어가
     * 다음 제출이 403 이 된다. 새 토큰은 화면이 실제로 쓸 때 만들어진다.
     */
    void rotate(HttpServletRequest request, HttpServletResponse response) {
        tokens.saveToken(null, request, response);
        handler.handle(request, response, tokens.loadDeferredToken(request, response)::get);
    }
}
