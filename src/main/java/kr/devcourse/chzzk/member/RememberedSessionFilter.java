package kr.devcourse.chzzk.member;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * 로그인 유지 토큰으로 되살린 세션이 그 토큰보다 오래가지 않게 한다(ADR 0006). 세션은 요청이 이어지는 한 끝나지 않으므로,
 * 확인하지 않으면 복사한 쿠키로 만든 세션이 주인의 로그아웃이나 30일 만료 뒤에도 살아 있다.
 *
 * <p>토큰이 없어졌으면 세션에서 로그인 정보를 빼고 비로그인 요청으로 이어 간다. 그다음은 보통 비로그인 요청과 같다:
 * 유효한 새 쿠키를 함께 보냈으면 다시 되살아나고, 로그인 전용 화면은 로그인 화면으로 가며, WebSocket 핸드셰이크는 401 이다.
 * 이미 열린 WebSocket 연결은 필터를 다시 지나지 않아 끊지 않는다(DeletedMemberFilter 와 같은 한계).
 *
 * <p>되살린 세션의 요청에만 기본 키 조회가 한 번 는다. 비로그인과 비밀번호로 로그인한 세션은 조회하지 않는다.
 * CsrfFilter 뒤에 둔다(SecurityConfig): 로그인이 끝나면 CSRF 토큰도 바꾸는데, 검사 전에 바꾸면 옳은 토큰으로 온 이 요청이 403 이 된다.
 * 스프링 빈으로 등록하지 않는다(DeletedMemberFilter 와 같은 이유).
 */
class RememberedSessionFilter extends OncePerRequestFilter {

    private static final String CONTEXT_KEY = HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY;

    private final RememberedLoginService logins;

    private final CsrfTokenRotation csrfTokens;

    RememberedSessionFilter(RememberedLoginService logins, CsrfTokenRotation csrfTokens) {
        this.logins = logins;
        this.csrfTokens = csrfTokens;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (SecurityContextHolder.getContext().getAuthentication() instanceof RememberedAuthentication remembered
                && !logins.isActive(remembered.tokenHash())) {
            SecurityContextHolder.clearContext();
            // 앱이 쿠키를 실어 부르는 API 는 Set-Cookie 를 버리므로 답만 비로그인으로 하고, 정리는 다음 화면 요청에 맡긴다(DeletedMemberFilter 와 같다)
            if (!SecurityConfig.APP_CALLS.matches(request)) {
                // SignalingConfig 는 세션에서 직접 로그인 정보를 읽으므로 이 요청의 컨텍스트만 비워서는 부족하다
                removeFromSession(request.getSession(false), remembered);
                // 같은 브라우저의 새 로그인이 대신했으면 그 로그인이 이미 CSRF 토큰을 바꿨다. 또 바꾸면 방금 받은 화면의 폼이 403 이 된다(#189).
                // 세션이 아니라 DB 에 묻는다: Redis 세션은 요청마다 복사본이라 겹친 요청의 새 로그인이 보이지 않는다
                if (!logins.isReplaced(remembered.tokenHash())) {
                    // 되살아난 옛 화면이 로그인이 끝난 것을 알게 한다(#187)
                    csrfTokens.rotate(request, response);
                }
            }
        }
        chain.doFilter(request, response);
    }

    /**
     * 세션의 로그인 정보가 아직 그 되살린 인증일 때만 뺀다. 이 요청이 시작된 뒤 같은 세션에서 비밀번호로 로그인했다면
     * (새 인증을 저장한 다음 옛 토큰을 만료시킨다) 세션에는 이미 새 인증이 있고, 그것을 빼면 본인이 로그아웃된다.
     * 두 요청이 세션 객체를 함께 쓰는 단독 모드의 이야기다. Redis 세션에서는 겹친 요청의 새 로그인이 이 요청의 복사본에 보이지 않는다.
     */
    private static void removeFromSession(HttpSession session, RememberedAuthentication remembered) {
        if (session != null && session.getAttribute(CONTEXT_KEY) instanceof SecurityContext stored
                && remembered.equals(stored.getAuthentication())) {
            session.removeAttribute(CONTEXT_KEY);
        }
    }
}
