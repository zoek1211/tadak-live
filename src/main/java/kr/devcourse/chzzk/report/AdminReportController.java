package kr.devcourse.chzzk.report;

import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import kr.devcourse.chzzk.member.MemberLockTimeoutException;
import kr.devcourse.chzzk.member.MemberPrincipal;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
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
 * 운영자인지는 모든 요청이 {@link ModerationProperties#requireAdmin}으로 먼저 확인한다(아니면 403). 화면의 링크를 숨기는 것은 편의일 뿐이다.
 */
@Controller
class AdminReportController {

    private static final Logger log = LoggerFactory.getLogger(AdminReportController.class);

    private final ReportService reports;
    private final ModerationProperties moderation;

    AdminReportController(ReportService reports, ModerationProperties moderation) {
        this.reports = reports;
        this.moderation = moderation;
    }

    /** 처리 안 된 신고 목록(최신순). */
    @GetMapping("/admin/reports")
    String list(@AuthenticationPrincipal MemberPrincipal me, Model model) {
        moderation.requireAdmin(me);
        model.addAttribute("reports", reports.open());
        return "moderation/admin-reports";
    }

    /** 신고된 콘텐츠를 지우고, 같은 대상의 신고를 함께 닫는다. */
    @PostMapping("/admin/reports/{id}/delete-content")
    String deleteContent(@PathVariable Long id, @AuthenticationPrincipal MemberPrincipal me) {
        moderation.requireAdmin(me);
        reports.deleteContent(id);
        return "redirect:/admin/reports";
    }

    /** 신고된 회원의 이용을 정지하고, 그 회원에 대한 신고를 함께 닫는다. */
    @PostMapping("/admin/reports/{id}/suspend-member")
    String suspendMember(@PathVariable Long id, @AuthenticationPrincipal MemberPrincipal me) {
        moderation.requireAdmin(me);
        // 감사 기록: 되돌리기 어려운 운영자 처분은 누가 언제 누구에게 했는지 남긴다. 서비스의 트랜잭션이 커밋된 뒤이고,
        // 실제로 정지됐을 때만(Optional 이 차 있을 때만) 남긴다: 감사 기록에서는 빠진 줄보다 일어나지 않은 일이 적힌 줄이 더 나쁘다.
        // 번호만 남기고 아이디·닉네임은 남기지 않는다(회원이 탈퇴한 뒤에도 남는 기록이라)
        reports.suspendMember(id).ifPresent(suspendedMemberId -> log.info(
                "이용 정지: 운영자 회원 번호={}, 대상 회원 번호={}, 신고 번호={}", me.memberId(), suspendedMemberId, id));
        return "redirect:/admin/reports";
    }

    /** 대상이 이미 사라진 신고를 한 번에 닫는다(방송을 지운 뒤 남은 댓글 신고 등). */
    @PostMapping("/admin/reports/close-gone")
    String closeGone(@AuthenticationPrincipal MemberPrincipal me) {
        moderation.requireAdmin(me);
        reports.closeAllGone();
        return "redirect:/admin/reports";
    }

    /** 문제 없음: 콘텐츠는 그대로 두고 같은 대상의 신고만 닫는다. */
    @PostMapping("/admin/reports/{id}/dismiss")
    String dismiss(@PathVariable Long id, @AuthenticationPrincipal MemberPrincipal me) {
        moderation.requireAdmin(me);
        reports.dismiss(id);
        return "redirect:/admin/reports";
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

    /** 그 회원의 다른 처리(탈퇴 등)를 기다리다 시간 초과(#179): 아무것도 처리하지 않았으므로 목록을 다시 보여 주며 503 으로 알린다. */
    @ExceptionHandler(MemberLockTimeoutException.class)
    @ResponseStatus(HttpStatus.SERVICE_UNAVAILABLE)
    String lockTimeout(MemberLockTimeoutException e, Model model) {
        model.addAttribute("error", e.getMessage());
        model.addAttribute("reports", reports.open());
        return "moderation/admin-reports";
    }
}
