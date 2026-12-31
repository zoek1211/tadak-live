package kr.devcourse.chzzk.member;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;

/** 웹 테스트로는 시점을 맞출 수 없는 경합만 여기서 확인한다. 나머지 동작은 RememberedLoginWebTest 에 있다. */
class RememberedSessionFilterTest {

    private static final String KEY = HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY;
    private static final MemberPrincipal ME = new MemberPrincipal(new Member("racer1", "hash", "겹친이"));

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void 확인하는_사이에_같은_세션에서_비밀번호로_로그인했으면_새_로그인과_CSRF_토큰을_그대로_둔다() throws Exception {
        MockHttpServletRequest request = rememberedRequest();
        SecurityContext passwordLogin = new SecurityContextImpl(
                UsernamePasswordAuthenticationToken.authenticated(ME, null, List.of()));

        // 다른 요청의 로그인: 새 인증을 세션에 저장한 다음 옛 토큰을 만료시킨다(세션 객체를 함께 쓰는 단독 모드)
        CsrfTokenRotation csrfTokens = filterEndedLogin(request, true, () -> request.getSession().setAttribute(KEY, passwordLogin));

        assertThat(request.getSession().getAttribute(KEY)).isSameAs(passwordLogin);
        // 새 로그인의 화면이 이미 받은 토큰을 바꾸면 그 화면의 폼이 403 이 된다(#189)
        verify(csrfTokens, never()).rotate(any(), any());
    }

    @Test
    void 되살린_로그인이_끝났으면_세션에서_빼고_CSRF_토큰을_바꾼다() throws Exception {
        MockHttpServletRequest request = rememberedRequest();

        CsrfTokenRotation csrfTokens = filterEndedLogin(request, false, () -> { });

        assertThat(request.getSession().getAttribute(KEY)).isNull();
        verify(csrfTokens).rotate(any(), any());
    }

    /** Redis 세션은 요청마다 복사본이라, 겹친 요청의 새 로그인이 이 요청의 세션에는 보이지 않는다. */
    @Test
    void 새_로그인이_세션에_보이지_않아도_바뀐_토큰이면_CSRF_토큰을_그대로_둔다() throws Exception {
        CsrfTokenRotation csrfTokens = filterEndedLogin(rememberedRequest(), true, () -> { });

        verify(csrfTokens, never()).rotate(any(), any());
    }

    /** 되살린 로그인이 세션과 이 요청의 컨텍스트에 있는 요청. */
    private static MockHttpServletRequest rememberedRequest() {
        var remembered = new RememberedAuthentication("key", ME, ME.getAuthorities(), "old-token-hash");
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.getSession().setAttribute(KEY, new SecurityContextImpl(remembered));
        SecurityContextHolder.setContext(new SecurityContextImpl(remembered));
        return request;
    }

    /** 토큰이 끝난 요청을 필터에 통과시킨다. replaced 는 새 로그인이 그 토큰을 대신했는지, meanwhile 은 토큰을 확인하는 사이에 다른 요청이 한 일이다. */
    private static CsrfTokenRotation filterEndedLogin(MockHttpServletRequest request, boolean replaced, Runnable meanwhile) throws Exception {
        RememberedLoginService logins = mock(RememberedLoginService.class);
        when(logins.isActive("old-token-hash")).thenAnswer(call -> {
            meanwhile.run();
            return false;
        });
        when(logins.isReplaced("old-token-hash")).thenReturn(replaced);
        CsrfTokenRotation csrfTokens = mock(CsrfTokenRotation.class);
        new RememberedSessionFilter(logins, csrfTokens).doFilter(request, new MockHttpServletResponse(), new MockFilterChain());
        return csrfTokens;
    }
}
