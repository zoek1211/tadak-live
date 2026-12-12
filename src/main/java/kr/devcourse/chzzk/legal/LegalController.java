package kr.devcourse.chzzk.legal;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * 개인정보처리방침·이용약관·지원 페이지(비로그인 공개). 내용은 템플릿에 있고, 연락처·시행일·탈퇴 켜짐 여부만 설정에서 받는다.
 * 계약: SPEC-legal-pages.md, 이용약관은 SPEC-ugc-moderation.md 가정 5
 */
@Controller
class LegalController {

    private final LegalProperties legal;

    LegalController(LegalProperties legal) {
        this.legal = legal;
    }

    /** 스토어 등록 정보의 "개인정보 처리방침 URL"이 가리키는 주소라 경로를 바꾸지 않는다. */
    @GetMapping("/privacy")
    String privacy(Model model) {
        model.addAttribute("legal", legal);
        return "legal/privacy";
    }

    /** 이용약관. 회원가입의 필수 동의 체크박스와 바닥글이 이 주소를 가리킨다(SPEC-ugc-moderation.md 가정 5). */
    @GetMapping("/terms")
    String terms(Model model) {
        model.addAttribute("legal", legal);
        return "legal/terms";
    }

    /** 스토어 등록 정보의 "지원 URL"이 가리키는 주소라 경로를 바꾸지 않는다. */
    @GetMapping("/support")
    String support(Model model) {
        model.addAttribute("legal", legal);
        return "legal/support";
    }
}
