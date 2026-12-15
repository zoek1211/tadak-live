package kr.devcourse.chzzk.member;

import java.time.Instant;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * 내 정보 화면(SPEC-account-deletion.md 가정 5). 아이디·닉네임·가입일을 보여 주고, 탈퇴 기능이 켜져 있으면 "회원 탈퇴" 입구를 둔다.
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

    private final MemberService members;
    private final AccountDeletionSettings deletion;

    AccountController(MemberService members, AccountDeletionSettings deletion) {
        this.members = members;
        this.deletion = deletion;
    }

    /** 로그인한 회원의 정보. 세션의 닉네임은 로그인 때 값이라, 화면에는 DB 의 지금 값을 읽어 보여 준다. */
    @GetMapping("/account")
    String account(@AuthenticationPrincipal MemberPrincipal me, Model model) {
        // 회원 행은 지우지 않으므로(탈퇴는 익명화, ADR 0005) 로그인한 회원의 행은 늘 있다. 없으면 데이터가 깨진 것이라 500 으로 드러낸다
        Member member = members.findById(me.memberId())
                .orElseThrow(() -> new IllegalStateException("로그인한 회원의 행이 없습니다"));
        model.addAttribute("account", new AccountView(member.getLoginId(), member.getNickname(), member.getJoinedAt()));
        model.addAttribute("deletionEnabled", deletion.enabled());
        return "member/account";
    }
}
