package kr.devcourse.chzzk.member;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.time.Instant;
import java.util.Map;
import java.util.List;
import kr.devcourse.chzzk.moderation.BlockService;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.security.web.csrf.CsrfLogoutHandler;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

/**
 * 내 정보 화면과 회원 탈퇴 화면(SPEC-account-deletion.md 가정 3·5). 아이디·닉네임·가입일과 차단한 회원 목록을 보여 주고, 탈퇴 기능이 켜져 있으면
 * "회원 탈퇴"로 들어가 비밀번호를 다시 넣어 탈퇴한다. 기능이 꺼져 있으면 탈퇴 경로는 404 다(링크만 숨기면 주소를 쳐서 들어올 수 있다).
 * 로그인이 필요한 경로라 비로그인 요청은 SecurityConfig 가 로그인 화면으로 보낸다.
 */
@Controller
class AccountController {

    /**
     * 내 정보 화면에 보이는 값만 담는다. 엔티티(Member)를 그대로 넘기지 않는다: 화면이 비밀번호 해시까지 쥐지 않게 하고,
     * 엔티티 구조가 바뀌어도(지연 로딩 연관 등) 화면이 영향을 받지 않게 한다.
     */
    record AccountView(String loginId, String nickname, Instant joinedAt) {
    }

    /**
     * 내가 차단한 회원 한 명. 해제는 차단 행 번호({@code blockId})로 한다: 회원 번호는 화면에 내지 않는다(CODING_STANDARDS).
     */
    record BlockedMemberView(Long blockId, String nickname, Instant blockedAt) {
    }

    /** 탈퇴 비밀번호를 세션당 몇 번까지 틀릴 수 있는지. 이만큼 틀리면 세션을 끝낸다(스펙 가정 3, 2026-12-11 결정). */
    static final int MAX_PASSWORD_FAILURES = 5;
    /** 틀린 횟수를 세는 세션 속성. 세션에 두므로 단독(메모리)·클러스터(Redis) 모드에서 같은 코드로 동작한다. */
    static final String FAILURES_ATTRIBUTE = AccountController.class.getName() + ".passwordFailures";

    private final MemberService members;
    private final AccountDeletionSettings deletion;
    private final AccountDeletionService accountDeletion;
    private final BlockService blocks;
    private final MemberRememberMeServices rememberMe;
    private final SecurityContextLogoutHandler logoutHandler = new SecurityContextLogoutHandler();
    private final CsrfLogoutHandler csrfLogoutHandler;

    AccountController(MemberService members, AccountDeletionSettings deletion, AccountDeletionService accountDeletion,
                      BlockService blocks, MemberRememberMeServices rememberMe, CsrfTokenRepository csrfTokens) {
        this.blocks = blocks;
        this.rememberMe = rememberMe;
        this.csrfLogoutHandler = new CsrfLogoutHandler(csrfTokens);
        this.members = members;
        this.deletion = deletion;
        this.accountDeletion = accountDeletion;
    }

    /** 로그인한 회원의 정보. 세션의 닉네임은 로그인 때 값이라, 화면에는 DB 의 지금 값을 읽어 보여 준다. */
    @GetMapping("/account")
    String account(@AuthenticationPrincipal MemberPrincipal me, Model model) {
        // 회원 행은 지우지 않으므로(탈퇴는 익명화, ADR 0005) 로그인한 회원의 행은 늘 있다. 없으면 데이터가 깨진 것이라 500 으로 드러낸다
        Member member = members.findById(me.memberId())
                .orElseThrow(() -> new IllegalStateException("로그인한 회원의 행이 없습니다"));
        model.addAttribute("account", new AccountView(member.getLoginId(), member.getNickname(), member.getJoinedAt()));
        model.addAttribute("deletionEnabled", deletion.enabled());
        // 차단한 회원 목록(SPEC-ugc-moderation.md 가정 3). 차단 저장소는 회원을 번호로만 알아, 닉네임은 여기서 찾는다.
        // 탈퇴한 회원의 차단은 탈퇴 때 지워지므로 여기 남아 있지 않다
        List<BlockService.Block> myBlocks = blocks.blocksOf(me.memberId());
        // 닉네임은 한 번에 읽는다: 차단마다 회원을 한 명씩 조회하면 차단 수만큼 쿼리가 나간다(N+1)
        Map<Long, String> nicknames = members.nicknamesOf(myBlocks.stream().map(BlockService.Block::blockedId).toList());
        model.addAttribute("blockedMembers", myBlocks.stream()
                .map(block -> new BlockedMemberView(block.id(),
                        nicknames.getOrDefault(block.blockedId(), Member.DELETED_NICKNAME), block.blockedAt()))
                .toList());
        return "member/account";
    }

    /** 탈퇴 안내와 비밀번호 입력 화면. 지워지는 것과 남는 것을 먼저 읽게 한다. */
    @GetMapping("/account/delete")
    String deleteForm() {
        requireEnabled();
        return "member/account-delete";
    }

    /**
     * 비밀번호를 확인하고 탈퇴시킨 뒤 로그아웃한다. 틀리면 같은 화면에 400 과 오류를 보이고 아무것도 바꾸지 않는다.
     * 같은 회원의 다른 처리를 기다리다 시간 초과되면 같은 화면에 503 과 안내를 보인다(#179).
     * 같은 세션에서 다섯 번째로 틀리면 세션을 끝내 로그인 화면으로 보낸다: 세션을 훔친 사람이 비밀번호를 무한히 맞혀 보며
     * 되돌릴 수 없는 탈퇴를 일으키지 못하게 한다. 같은 세션의 동시 요청이 겹치면 몇 번 더 시도될 수 있다(정확한 5번이 요건은 아님).
     */
    @PostMapping("/account/delete")
    String delete(@AuthenticationPrincipal MemberPrincipal me, @RequestParam(required = false) String password,
                  HttpServletRequest request, HttpServletResponse response, Model model) {
        requireEnabled();
        HttpSession session = request.getSession();
        try {
            accountDeletion.delete(me.memberId(), password);
        } catch (WrongPasswordException e) {
            int failures = failures(session) + 1;
            if (failures >= MAX_PASSWORD_FAILURES) {
                logOut(request, response);
                return "redirect:/login?locked";
            }
            session.setAttribute(FAILURES_ATTRIBUTE, failures);
            response.setStatus(HttpStatus.BAD_REQUEST.value());
            model.addAttribute("error", e.getMessage() + " " + (MAX_PASSWORD_FAILURES - failures)
                    + "번 더 틀리면 로그아웃됩니다.");
            return "member/account-delete";
        } catch (MemberLockTimeoutException e) {
            // 비밀번호를 확인하기 전에 멈췄으므로 틀린 횟수로 세지 않는다(#179)
            response.setStatus(HttpStatus.SERVICE_UNAVAILABLE.value());
            model.addAttribute("error", e.getMessage());
            return "member/account-delete";
        }
        // 회원은 이미 익명화됐다. 이 세션도 끝내고(다른 기기의 세션은 DeletedMemberFilter, #69) 목록에서 탈퇴 안내를 보인다
        logOut(request, response);
        return "redirect:/broadcasts?deleted";
    }

    /** 꺼져 있으면 없는 주소처럼 404. */
    private void requireEnabled() {
        if (!deletion.enabled()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
    }

    private static int failures(HttpSession session) {
        return session.getAttribute(FAILURES_ATTRIBUTE) instanceof Integer count ? count : 0;
    }

    /**
     * POST /logout 과 같은 정리: 로그인 유지 토큰을 지우고, 세션을 끝내고, 보안 컨텍스트를 비우고, CSRF 토큰을 지운다.
     * CSRF 토큰이 바뀌어야 뒤로 가기로 되살아난 옛 화면이 로그아웃을 안다(#187).
     * 로그인 유지 토큰을 남기면 비밀번호를 5번 틀려 로그아웃시켜도 다음 요청에서 바로 다시 로그인된다.
     */
    private void logOut(HttpServletRequest request, HttpServletResponse response) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        rememberMe.logout(request, response, authentication);
        logoutHandler.logout(request, response, authentication);
        csrfLogoutHandler.logout(request, response, authentication);
    }
}
