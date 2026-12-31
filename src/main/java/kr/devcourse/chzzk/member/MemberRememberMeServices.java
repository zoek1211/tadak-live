package kr.devcourse.chzzk.member;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.UUID;
import kr.devcourse.chzzk.appclient.AppClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.web.authentication.rememberme.AbstractRememberMeServices;
import org.springframework.security.web.authentication.rememberme.InvalidCookieException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.TransactionException;

/**
 * Spring Security remember-me 에 끼우는 로그인 유지(ADR 0006): 쿠키를 읽고 쓰고, 토큰은 {@link RememberedLoginService}에 맡긴다.
 * 앱에서는 늘 유지하고, 웹에서는 로그인 화면의 "로그인 유지"(remember-me)를 골랐을 때만 유지한다.
 *
 * <p>Spring 의 PersistentTokenBasedRememberMeServices 를 쓰지 않는다: 쓸 때마다 토큰을 바꾸고 옛 토큰이 다시 오면
 * 도난으로 보아 모든 토큰을 지우는데, 앱을 켠 직후의 동시 요청이나 응답 쿠키를 버리는 요청이 도난으로 오해받는다.
 */
@Component
class MemberRememberMeServices extends AbstractRememberMeServices {

    private static final Logger log = LoggerFactory.getLogger(MemberRememberMeServices.class);

    /** 이 요청의 쿠키가 새 로그인으로 바뀐 옛 토큰이라는 표시(요청 속성). {@link #cancelCookie}가 본다. */
    private static final String REPLACED_ATTRIBUTE = MemberRememberMeServices.class.getName() + ".replaced";

    private final RememberedLoginService logins;

    /**
     * @param secureCookie 세션 쿠키의 Secure 설정(CHZZK_COOKIE_SECURE). 두 쿠키의 보호 수준이 어긋나지 않게 같은 값을 쓴다
     */
    MemberRememberMeServices(RememberedLoginService logins, UserDetailsService userDetailsService,
                             @Value("${server.servlet.session.cookie.secure}") boolean secureCookie) {
        // key 는 같은 요청 안에서 이 클래스가 만든 인증인지 확인하는 데만 쓰여, 인스턴스마다 달라도 된다
        super(UUID.randomUUID().toString(), userDetailsService);
        this.logins = logins;
        if (secureCookie) {
            setUseSecureCookie(true);
        }
        // false 로 정하지는 않는다: 정하지 않으면 요청이 HTTPS 일 때(CHZZK_SSL_ENABLED, 프록시 헤더) Secure 가 붙는다
        // Lax: 다른 사이트의 링크로 들어온 화면 이동에는 실리고, 다른 사이트가 보낸 POST 에는 실리지 않는다
        setCookieCustomizer(cookie -> cookie.setAttribute("SameSite", "Lax"));
    }

    @Override
    protected boolean rememberMeRequested(HttpServletRequest request, String parameter) {
        return AppClient.isApp(request.getHeader(HttpHeaders.USER_AGENT)) || super.rememberMeRequested(request, parameter);
    }

    /**
     * 로그인에 성공했다. 이 기기에 남아 있던 토큰은 새 로그인이 유지를 골랐는지와 관계없이 먼저 버린다:
     * 남겨 두면 새 세션이 끝난 뒤 앞서 로그인했던 회원으로 되살아난다. 그 토큰으로 되살린 다른 세션도 함께 끝난다.
     *
     * <p>이때 로그인은 이미 세션에 저장됐다. 토큰 저장소의 오류를 밖으로 내면 로그인된 회원이 500 화면을 보고,
     * 가입은 회원이 만들어졌는데도 실패로 보인다. 로그인 유지는 덤이라 기록만 남기고 유지 없이 이어 간다.
     */
    @Override
    public void loginSuccess(HttpServletRequest request, HttpServletResponse response, Authentication authentication) {
        if (extractRememberMeCookie(request) != null) {
            cancelCookie(request, response);
        }
        try {
            // 지우지 않고 바뀌었다고 표시한다: 이 로그인과 겹쳐 온 요청이 로그인이 끝난 것으로 오해하지 않게(#189)
            String presented = extractRememberMeCookie(request);
            if (presented != null) {
                logins.replace(presented);
            }
            super.loginSuccess(request, response, authentication);
        } catch (DataAccessException | TransactionException e) {
            // 토큰은 적지 않는다: 원문은 DB 로 보내지 않으므로 예외에도 들어 있지 않다
            log.warn("로그인 유지 토큰을 저장하지 못했습니다. 이번 로그인은 유지되지 않습니다", e);
        }
    }

    @Override
    protected void onLoginSuccess(HttpServletRequest request, HttpServletResponse response, Authentication authentication) {
        MemberPrincipal me = (MemberPrincipal) authentication.getPrincipal();
        setCookie(new String[] {logins.issue(me.memberId())}, (int) RememberedLoginService.VALIDITY.toSeconds(),
                request, response);
    }

    /**
     * 상위 클래스가 로그인 실패 때 쿠키를 지우므로, 쓸 곳이 없어진 토큰도 서버에서 함께 지운다.
     * 되살린 세션에서 비밀번호를 틀렸다면 그 세션도 토큰과 함께 끝난다(이미 로그인 화면에 있으니 다시 입력하면 된다).
     */
    @Override
    protected void onLoginFail(HttpServletRequest request, HttpServletResponse response) {
        forgetPresented(request);
    }

    @Override
    protected UserDetails processAutoLoginCookie(String[] cookieTokens, HttpServletRequest request,
                                                 HttpServletResponse response) {
        // 이 예외를 받으면 상위 클래스가 쿠키를 지우고 비로그인으로 이어 간다. 토큰 값은 기록에 남기지 않는다
        return logins.restore(cookieTokens[0]).orElseThrow(() -> {
            if (logins.isReplaced(RememberedLoginService.hash(cookieTokens[0]))) {
                request.setAttribute(REPLACED_ATTRIBUTE, true);
            }
            return new InvalidCookieException("unknown remember-me token");
        });
    }

    /**
     * 새 로그인으로 바뀐 옛 토큰을 들고 온 요청이면 쿠키를 지우지 않는다(#189). 로그인과 겹쳐 떠난 요청이라, 이 응답이 로그인 응답보다
     * 늦게 닿으면 이름이 같은 새 쿠키가 지워져 앱을 다시 켤 때 로그인이 풀린다. 옛 토큰은 이미 만료돼 쿠키가 남아도 쓸 수 없다.
     */
    @Override
    protected void cancelCookie(HttpServletRequest request, HttpServletResponse response) {
        if (request.getAttribute(REPLACED_ATTRIBUTE) == null) {
            super.cancelCookie(request, response);
        }
    }

    /** 되살린 인증에 출처 토큰의 해시를 남긴다: RememberedSessionFilter 가 요청마다 그 토큰이 살아 있는지 확인한다. */
    @Override
    protected Authentication createSuccessfulAuthentication(HttpServletRequest request, UserDetails user) {
        var authentication = new RememberedAuthentication(getKey(), (MemberPrincipal) user, user.getAuthorities(),
                RememberedLoginService.hash(extractRememberMeCookie(request)));
        authentication.setDetails(getAuthenticationDetailsSource().buildDetails(request));
        return authentication;
    }

    /** 로그아웃: 쿠키를 지우고 이 기기의 토큰을 서버에서도 지운다. 다른 기기의 로그인은 그대로 둔다. */
    @Override
    public void logout(HttpServletRequest request, HttpServletResponse response, Authentication authentication) {
        forgetPresented(request);
        super.logout(request, response, authentication);
    }

    /** 토큰이 이미 쿠키에 쓸 수 있는 글자뿐이라 다시 인코딩하지 않는다. */
    @Override
    protected String encodeCookie(String[] cookieTokens) {
        return cookieTokens[0];
    }

    /** {@link #encodeCookie}의 반대. 상위 클래스의 디코딩은 깨진 값(%zz 등)에서 500 이 날 수 있어 쓰지 않는다. */
    @Override
    protected String[] decodeCookie(String cookieValue) {
        return new String[] {cookieValue};
    }

    /** 요청이 가져온 쿠키의 토큰을 서버에서 지운다. */
    private void forgetPresented(HttpServletRequest request) {
        String token = extractRememberMeCookie(request);
        if (token != null) {
            logins.forget(token);
        }
    }
}
