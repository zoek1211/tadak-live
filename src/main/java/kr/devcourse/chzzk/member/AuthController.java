package kr.devcourse.chzzk.member;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import kr.devcourse.chzzk.appclient.AppClient;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.RememberMeServices;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;

/** 가입·로그인 화면과 가입 처리. 로그인·로그아웃 처리 자체는 Spring Security 필터(POST /login, POST /logout)가 한다. */
@Controller
class AuthController {

    private final MemberService members;
    private final RememberMeServices rememberMe;
    private final SecurityContextRepository securityContextRepository = new HttpSessionSecurityContextRepository();

    private final CsrfTokenRotation csrfTokens;

    AuthController(MemberService members, RememberMeServices rememberMe, CsrfTokenRotation csrfTokens) {
        this.members = members;
        this.csrfTokens = csrfTokens;
        this.rememberMe = rememberMe;
    }

    @GetMapping("/signup")
    String signUpForm() {
        return "member/signup";
    }

    /** 가입하고 바로 로그인시킨다. 체크하지 않은 체크박스는 아예 전송되지 않으므로 agreeTerms 기본값은 false 다. */
    @PostMapping("/signup")
    String signUp(@RequestParam String loginId, @RequestParam String password, @RequestParam String nickname,
                  @RequestParam(defaultValue = "false") boolean agreeTerms,
                  HttpServletRequest request, HttpServletResponse response) {
        Member member = members.signUp(loginId, password, nickname, agreeTerms);
        logIn(member, request, response);
        return "redirect:/";
    }

    @ExceptionHandler(InvalidSignUpException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    String rejectSignUp(InvalidSignUpException e, HttpServletRequest request, Model model) {
        model.addAttribute("errors", e.getReasons());
        model.addAttribute("loginId", request.getParameter("loginId"));
        model.addAttribute("nickname", request.getParameter("nickname"));
        // 다른 칸 때문에 거절됐을 때 이미 한 체크를 다시 하지 않아도 되게 되돌려 준다(비밀번호는 되돌리지 않음).
        model.addAttribute("agreeTerms", "true".equals(request.getParameter("agreeTerms")));
        return "member/signup";
    }

    /**
     * @param locked    탈퇴 화면에서 비밀번호를 여러 번 틀려 로그아웃된 뒤 왔는지(AccountController)
     * @param userAgent 앱이면 로그인이 늘 유지되므로 "로그인 유지" 체크박스 대신 안내를 보인다(ADR 0006)
     */
    @GetMapping("/login")
    String loginForm(@RequestParam(required = false) String error, @RequestParam(required = false) String locked,
                     @RequestHeader(value = HttpHeaders.USER_AGENT, required = false) String userAgent, Model model) {
        model.addAttribute("failed", error != null);
        model.addAttribute("locked", locked != null);
        model.addAttribute("alwaysRemembered", AppClient.isApp(userAgent));
        return "member/login";
    }

    private void logIn(Member member, HttpServletRequest request, HttpServletResponse response) {
        if (request.getSession(false) != null) {
            request.changeSessionId();
        }
        // 로그인 필터가 해 주던 일이다. 같은 브라우저에서 앞서 로그인했던 회원의 화면이 뒤로 가기로 보이지 않게 한다(#187)
        csrfTokens.rotate(request, response);
        MemberPrincipal principal = new MemberPrincipal(member);
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                principal, null, principal.getAuthorities()));
        SecurityContextHolder.setContext(context);
        securityContextRepository.saveContext(context, request, response);
        // 로그인 필터를 지나지 않는 로그인이라 로그인 유지도 직접 알린다: 앱에서 가입한 회원도 다시 켰을 때 로그인되어 있어야 한다.
        // 가입 화면에는 "로그인 유지" 체크박스가 없어 웹에서는 유지하지 않는다
        rememberMe.loginSuccess(request, response, context.getAuthentication());
    }
}
