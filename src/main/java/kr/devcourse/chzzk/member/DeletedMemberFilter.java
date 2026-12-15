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
 * 탈퇴한 회원의 남은 세션을 끊는다(SPEC-account-deletion.md 가정 4 A). 다른 기기(예: 휴대폰 앱)에 로그인해 둔 세션이 남으면
 * 그 세션으로 댓글을 쓸 수 있으므로, 로그인된 요청마다 회원이 탈퇴했는지(deleted_at) 확인하고 탈퇴했으면 세션을 끝낸다.
 * 화면 요청은 로그인 화면으로 보내고, JSON(fetch)과 WebSocket 핸드셰이크는 401 로 답한다.
 *
 * <p>세션 저장소를 뒤지지 않고 요청 때 확인하므로 단독(메모리 세션)·클러스터(Redis 세션) 모드에서 같은 구현이다.
 * 로그인된 요청마다 기본 키 조회가 한 번 늘지만 가볍다. 정적 리소스와 헬스체크는 건너뛴다.
 * 이미 열린 WebSocket 연결은 필터를 다시 지나지 않지만, 탈퇴하면 그 회원의 라이브가 종료·삭제되어 방이 닫힌다(가정 7).
 *
 * <p>스프링 빈으로 등록하지 않는다(SecurityConfig 가 보안 필터 체인 안에 직접 넣는다): 빈이면 서블릿 필터로도 한 번 더 등록된다.
 */
class DeletedMemberFilter extends OncePerRequestFilter {

    /** 조회하지 않고 지나보내는 경로의 접두어. 세션 확인이 필요 없는 정적 파일·probe 다. */
    private static final List<String> SKIPPED_PREFIXES = List.of("/css/", "/js/", "/actuator/", "/favicon", "/apple-touch-icon");

    private final MemberRepository members;
    private final SecurityContextLogoutHandler logoutHandler = new SecurityContextLogoutHandler();

    DeletedMemberFilter(MemberRepository members) {
        this.members = members;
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
                || !members.existsByIdAndDeletedAtIsNotNull(me.memberId())) {
            chain.doFilter(request, response);
            return;
        }
        // POST /logout 과 같은 정리: 세션을 끝내고 보안 컨텍스트를 비운다
        logoutHandler.logout(request, response, authentication);
        if (expectsStatusOnly(request)) {
            response.sendError(HttpStatus.UNAUTHORIZED.value());
        } else {
            response.sendRedirect(request.getContextPath() + "/login");
        }
    }

    /**
     * 리다이렉트 대신 상태 코드로 답할 요청인지. fetch 는 리다이렉트를 따라가 로그인 화면 HTML 을 받으면 실패를 알 수 없고,
     * WebSocket 핸드셰이크는 리다이렉트를 따르지 않는다.
     */
    private static boolean expectsStatusOnly(HttpServletRequest request) {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        String accept = request.getHeader(HttpHeaders.ACCEPT);
        return path.startsWith("/ws/") || (accept != null && accept.contains(MediaType.APPLICATION_JSON_VALUE));
    }
}
