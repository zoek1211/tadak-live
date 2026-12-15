package kr.devcourse.chzzk.member;

import org.springframework.beans.factory.annotation.Value;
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

    private final MemberService members;
    private final boolean deletionEnabled;

    /**
     * @param deletionEnabled 탈퇴 기능 공개 여부(chzzk.account.deletion-enabled, 기본 꺼짐). 방송 정리·세션 끊기가 다 들어간 뒤(#70) 켠다.
     *                        처리방침·지원 페이지(LegalProperties)도 같은 설정을 읽어 안내를 맞춘다
     */
    AccountController(MemberService members, @Value("${chzzk.account.deletion-enabled:false}") boolean deletionEnabled) {
        this.members = members;
        this.deletionEnabled = deletionEnabled;
    }

    /** 로그인한 회원의 정보. 세션의 닉네임은 로그인 때 값이라, 화면에는 DB 의 지금 값을 읽어 보여 준다. */
    @GetMapping("/account")
    String account(@AuthenticationPrincipal MemberPrincipal me, Model model) {
        // 회원 행은 지우지 않으므로(탈퇴는 익명화, ADR 0005) 로그인한 회원의 행은 늘 있다. 없으면 데이터가 깨진 것이라 500 으로 드러낸다
        Member member = members.findById(me.memberId())
                .orElseThrow(() -> new IllegalStateException("로그인한 회원의 행이 없습니다"));
        model.addAttribute("account", member);
        model.addAttribute("deletionEnabled", deletionEnabled);
        return "member/account";
    }
}
