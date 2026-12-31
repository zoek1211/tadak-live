package kr.devcourse.chzzk.member;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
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

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void 확인하는_사이에_같은_세션에서_비밀번호로_로그인했으면_새_로그인을_지우지_않는다() throws Exception {
        MemberPrincipal me = new MemberPrincipal(new Member("racer1", "hash", "겹친이"));
        var remembered = new RememberedAuthentication("key", me, me.getAuthorities(), "old-token-hash");
        SecurityContext passwordLogin = new SecurityContextImpl(
                UsernamePasswordAuthenticationToken.authenticated(me, null, List.of()));
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.getSession().setAttribute(KEY, new SecurityContextImpl(remembered));
        SecurityContextHolder.setContext(new SecurityContextImpl(remembered));
        RememberedLoginService logins = mock(RememberedLoginService.class);
        // 다른 요청의 로그인: 새 인증을 세션에 저장한 다음 옛 토큰을 지운다
        when(logins.isActive("old-token-hash")).thenAnswer(call -> {
            request.getSession().setAttribute(KEY, passwordLogin);
            return false;
        });

        new RememberedSessionFilter(logins, mock(CsrfTokenRotation.class)).doFilter(request, new MockHttpServletResponse(), new MockFilterChain());

        assertThat(request.getSession().getAttribute(KEY)).isSameAs(passwordLogin);
    }
}
