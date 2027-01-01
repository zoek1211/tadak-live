package kr.devcourse.chzzk.member;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * 탈퇴했거나 이용이 정지된 회원의 남은 세션을 끊는다. 처음에는 탈퇴용으로 만들었고(SPEC-account-deletion.md 가정 4 A, 이름이 그래서다),
 * 이용 정지(SPEC-ugc-moderation.md 가정 7)가 같은 확인을 함께 쓴다: 정지된 회원이 로그인해 둔 세션으로 계속 글을 쓰지 못하게 한다.
 * 아래 설명의 "탈퇴"는 정지에도 그대로 해당한다.
 *
 * <p> 다른 기기(예: 휴대폰 앱)에 로그인해 둔 세션이 남으면
 * 그 세션으로 댓글을 쓸 수 있으므로, 로그인된 요청마다 회원이 탈퇴했는지(deleted_at) 확인하고 탈퇴했으면 세션을 끝낸다.
 * 화면 이동은 로그인 화면으로 보내고, fetch 와 WebSocket 핸드셰이크는 401 로 답한다.
 *
 * <p>세션 저장소를 뒤지지 않고 요청 때 확인하므로 단독(메모리 세션)·클러스터(Redis 세션) 모드에서 같은 구현이다.
 * 로그인된 요청마다 기본 키 조회가 한 번 늘지만 가볍다. 정적 리소스와 헬스체크는 건너뛴다.
 * 이미 열린 WebSocket 연결은 필터를 다시 지나지 않지만, 탈퇴하면 그 회원의 라이브가 종료·삭제되어 방이 닫힌다(가정 7).
 * 정지하면 방송 중인 라이브가 종료되어 방이 닫힌다. 정지된 회원이 시청자로 열어 둔 연결은 바로 끊지 않는다(알려진 한계:
 * 그 연결로는 영상만 받고 글을 쓸 수 없으며, 끊기면 새 핸드셰이크가 여기서 막힌다).
 *
 * <p>스프링 빈으로 등록하지 않는다(SecurityConfig 가 보안 필터 체인 안에 직접 넣는다): 빈이면 서블릿 필터로도 한 번 더 등록된다.
 */
class DeletedMemberFilter extends OncePerRequestFilter {

    /** 조회하지 않고 지나보내는 경로의 접두어. 세션 확인이 필요 없는 정적 파일·probe 다. */
    private static final List<String> SKIPPED_PREFIXES = List.of("/css/", "/js/", "/actuator/", "/favicon", "/apple-touch-icon");

    private final MemberRepository members;
    private final SecurityContextLogoutHandler logoutHandler = new SecurityContextLogoutHandler();
    private final CsrfTokenRotation csrfTokens;

    DeletedMemberFilter(MemberRepository members, CsrfTokenRotation csrfTokens) {
        this.members = members;
        this.csrfTokens = csrfTokens;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        return SKIPPED_PREFIXES.stream().anyMatch(path::startsWith);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        // 비로그인(익명) 요청은 조회하지 않는다
        if (authentication == null || !(authentication.getPrincipal() instanceof MemberPrincipal me)
                || !members.isDeletedOrSuspended(me.memberId())) {
            chain.doFilter(request, response);
            return;
        }
        // 앱이 쿠키를 실어 부르는 API 는 응답의 Set-Cookie 가 버려진다. 여기서 정리하면 CSRF 쿠키가 바뀐 것을 웹뷰가 끝내 모르므로(#187)
        // 비로그인(401)이라고 답만 하고, 세션은 다음 화면 요청이 여기를 지날 때 끝낸다. 그 사이의 다른 요청도 모두 여기서 막힌다
        if (SecurityConfig.APP_CALLS.matches(request)) {
            SecurityContextHolder.clearContext();
            response.sendError(HttpStatus.UNAUTHORIZED.value());
            return;
        }
        // POST /logout 과 같은 정리: 세션을 끝내고, 보안 컨텍스트를 비우고, CSRF 토큰을 바꾼다(되살아난 옛 화면을 가리는 기준, #187)
        logoutHandler.logout(request, response, authentication);
        csrfTokens.rotate(request, response);
        if (expectsStatusOnly(request)) {
            response.sendError(HttpStatus.UNAUTHORIZED.value());
        } else {
            response.sendRedirect(request.getContextPath() + "/login");
        }
    }

    /**
     * 리다이렉트 대신 상태 코드로 답할 요청인지. fetch 는 리다이렉트를 따라가 로그인 화면 HTML(200)을 받으면 실패를 알 수 없고,
     * WebSocket 핸드셰이크는 리다이렉트를 따르지 않는다.
     *
     * <p>클라이언트 코드가 특정 헤더(Accept)를 보낸다고 기대하지 않는다: 앱의 fetch 는 Content-Type 만 보내거나 헤더가 없기도 하다.
     * 그래서 브라우저가 스스로 붙이는 Sec-Fetch-Mode 를 기준으로 삼아 "화면 이동(navigate)만 리다이렉트, 나머지 fetch 는 401"로 본다.
     * 이 헤더가 없는 오래된 클라이언트는 화면 요청이 401 로 깨지지 않도록 JSON 헤더가 있을 때만 401 이다.
     */
    private static boolean expectsStatusOnly(HttpServletRequest request) {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        if (path.startsWith("/ws/")) {
            return true;
        }
        String fetchMode = request.getHeader("Sec-Fetch-Mode");
        if (fetchMode != null) {
            return !fetchMode.equals("navigate");
        }
        return mentionsJson(request.getHeader(HttpHeaders.ACCEPT)) || mentionsJson(request.getContentType());
    }

    private static boolean mentionsJson(String headerValue) {
        return headerValue != null && headerValue.contains(MediaType.APPLICATION_JSON_VALUE);
    }
}
