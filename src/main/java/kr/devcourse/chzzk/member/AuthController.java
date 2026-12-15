package kr.devcourse.chzzk.member;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;

/** 가입·로그인 화면과 가입 처리. 로그인·로그아웃 처리 자체는 Spring Security 필터(POST /login, POST /logout)가 한다. */
@Controller
class AuthController {

    private final MemberService members;
    private final SecurityContextRepository securityContextRepository = new HttpSessionSecurityContextRepository();

    AuthController(MemberService members) {
        this.members = members;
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
     * @param locked 탈퇴 화면에서 비밀번호를 여러 번 틀려 로그아웃된 뒤 왔는지(AccountController)
     */
    @GetMapping("/login")
    String loginForm(@RequestParam(required = false) String error, @RequestParam(required = false) String locked,
                     Model model) {
        model.addAttribute("failed", error != null);
        model.addAttribute("locked", locked != null);
        return "member/login";
    }

    private void logIn(Member member, HttpServletRequest request, HttpServletResponse response) {
        if (request.getSession(false) != null) {
            request.changeSessionId();
        }
        MemberPrincipal principal = new MemberPrincipal(member);
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                principal, null, principal.getAuthorities()));
        SecurityContextHolder.setContext(context);
        securityContextRepository.saveContext(context, request, response);
    }
}
