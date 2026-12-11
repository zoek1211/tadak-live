package kr.devcourse.chzzk.legal;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * 개인정보처리방침·지원 페이지(비로그인 공개). 내용은 템플릿에 있고, 연락처·시행일·탈퇴 켜짐 여부만 설정에서 받는다.
 * 계약: SPEC-legal-pages.md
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

    /** 스토어 등록 정보의 "지원 URL"이 가리키는 주소라 경로를 바꾸지 않는다. */
    @GetMapping("/support")
    String support(Model model) {
        model.addAttribute("legal", legal);
        return "legal/support";
    }
}
