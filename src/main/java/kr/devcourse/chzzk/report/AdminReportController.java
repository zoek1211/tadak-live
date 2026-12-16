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
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * 운영자 신고 처리 화면(SPEC-ugc-moderation.md 가정 7). 로그인은 보안 설정이 막고(비로그인이면 로그인 화면으로),
 * 운영자인지는 모든 요청이 {@link #requireAdmin}으로 먼저 확인한다(아니면 403). 화면의 링크를 숨기는 것은 편의일 뿐이다.
 */
@Controller
class AdminReportController {

    private final ReportService reports;
    private final ModerationProperties moderation;

    AdminReportController(ReportService reports, ModerationProperties moderation) {
        this.reports = reports;
        this.moderation = moderation;
    }

    /** 처리 안 된 신고 목록(최신순). */
    @GetMapping("/admin/reports")
    String list(@AuthenticationPrincipal MemberPrincipal me, Model model) {
        requireAdmin(me);
        model.addAttribute("reports", reports.open());
        return "moderation/admin-reports";
    }

    /** 신고된 콘텐츠를 지우고, 같은 대상의 신고를 함께 닫는다. */
    @PostMapping("/admin/reports/{id}/delete-content")
    String deleteContent(@PathVariable Long id, @AuthenticationPrincipal MemberPrincipal me) {
        requireAdmin(me);
        reports.deleteContent(id);
        return "redirect:/admin/reports";
    }

    /** 대상이 이미 사라진 신고를 한 번에 닫는다(방송을 지운 뒤 남은 댓글 신고 등). */
    @PostMapping("/admin/reports/close-gone")
    String closeGone(@AuthenticationPrincipal MemberPrincipal me) {
        requireAdmin(me);
        reports.closeAllGone();
        return "redirect:/admin/reports";
    }

    /** 문제 없음: 콘텐츠는 그대로 두고 같은 대상의 신고만 닫는다. */
    @PostMapping("/admin/reports/{id}/dismiss")
    String dismiss(@PathVariable Long id, @AuthenticationPrincipal MemberPrincipal me) {
        requireAdmin(me);
        reports.dismiss(id);
        return "redirect:/admin/reports";
    }

    private void requireAdmin(MemberPrincipal me) {
        if (!moderation.isAdmin(me)) {
            throw new AdminOnlyException();
        }
    }

    /** 운영자가 아님: 403 오류 화면. sendError 로 컨테이너의 오류 화면에 넘긴다(@ResponseStatus + void 는 빈 본문이 나간다). */
    @ExceptionHandler(AdminOnlyException.class)
    void forbidden(HttpServletResponse response) throws IOException {
        response.sendError(HttpServletResponse.SC_FORBIDDEN);
    }

    /** 없는 신고·이미 처리한 신고: 404 오류 화면. */
    @ExceptionHandler(ReportNotFoundException.class)
    void notFound(HttpServletResponse response) throws IOException {
        response.sendError(HttpServletResponse.SC_NOT_FOUND);
    }

    /** 이 신고에 할 수 없는 처리: 목록을 다시 보여 주며 이유를 알린다. */
    @ExceptionHandler(UnsupportedReportActionException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    String unsupported(UnsupportedReportActionException e, Model model) {
        model.addAttribute("error", e.getMessage());
        model.addAttribute("reports", reports.open());
        return "moderation/admin-reports";
    }
}
