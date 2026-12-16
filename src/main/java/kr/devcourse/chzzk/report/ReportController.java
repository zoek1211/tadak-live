package kr.devcourse.chzzk.report;

import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import kr.devcourse.chzzk.member.MemberPrincipal;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * 신고 화면과 접수(SPEC-ugc-moderation.md 가정 2). 로그인은 보안 설정이 막는다(비로그인이면 로그인 화면으로).
 * 앱의 웹 화면에서도 그대로 쓰도록 자바스크립트 팝업이 아니라 페이지로 만든다.
 */
@Controller
class ReportController {

    private final ReportService reports;

    ReportController(ReportService reports) {
        this.reports = reports;
    }

    /** 신고 화면: 무엇을 신고하는지 보여 주고 사유를 고르게 한다. */
    @GetMapping("/reports/new")
    String form(@RequestParam ReportRequestType type, @RequestParam Long id,
                @AuthenticationPrincipal MemberPrincipal me, Model model) {
        ReportService.Target target = reports.prepare(type, id, me.memberId());
        model.addAttribute("target", target);
        model.addAttribute("type", type);
        model.addAttribute("id", id);
        model.addAttribute("reasons", ReportReason.values());
        return "moderation/report-new";
    }

    /** 신고 접수. 끝나면 보던 화면으로 돌아가 접수 안내를 보여 준다(새로 고침해도 다시 접수되지 않게 리다이렉트). */
    @PostMapping("/reports")
    String submit(@RequestParam ReportRequestType type, @RequestParam Long id,
                  @RequestParam(required = false) String reason,
                  @RequestParam(required = false) String description,
                  @AuthenticationPrincipal MemberPrincipal me) {
        ReportService.Target target = reports.submit(type, id, me.memberId(), reason, description);
        return "redirect:" + target.returnUrlAfterReport();
    }

    /** 받을 수 없는 신고: 이유만 보여 준다. 고쳐서 다시 낼 수 있는 경우(사유·설명)는 뒤로 가기로 양식에 돌아간다. */
    @ExceptionHandler(InvalidReportException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    String reject(InvalidReportException e, Model model) {
        model.addAttribute("error", e.getMessage());
        return "moderation/report-new";
    }

    /**
     * 없는 대상: 404 오류 화면(error.html)으로 보낸다. @ResponseStatus + void 는 상태만 바꿔 빈 본문이 나가므로
     * sendError 로 컨테이너의 오류 화면에 넘긴다(댓글·방송 컨트롤러와 같은 방식).
     */
    @ExceptionHandler(ReportTargetNotFoundException.class)
    void notFound(HttpServletResponse response) throws IOException {
        response.sendError(HttpServletResponse.SC_NOT_FOUND);
    }
}
