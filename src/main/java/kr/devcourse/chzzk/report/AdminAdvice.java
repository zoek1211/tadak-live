package kr.devcourse.chzzk.report;

import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import kr.devcourse.chzzk.member.MemberPrincipal;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ModelAttribute;

/**
 * 운영자가 로그인해 있으면 모든 화면의 머리글이 처리 안 된 신고 수를 보여 줄 수 있게 모델에 싣는다(SPEC-ugc-moderation.md 가정 7).
 * 신고 알림 메일이 없으므로, 운영자가 평소처럼 사이트를 쓰다가 신고가 온 것을 알아채는 수단이다.
 * 운영자가 아닌 회원이 운영자 전용 요청을 보냈을 때의 403 처리도 여기 있다.
 */
@ControllerAdvice
class AdminAdvice {

    private final ReportService reports;
    private final ModerationProperties moderation;

    AdminAdvice(ReportService reports, ModerationProperties moderation) {
        this.reports = reports;
        this.moderation = moderation;
    }

    /**
     * 운영자면 처리 안 된 신고 수, 아니면 null(머리글에 아무것도 그리지 않는다).
     * 운영자 판정은 메모리에서 끝나므로, 운영자가 아닌 요청에는 DB 조회가 늘지 않는다.
     */
    @ModelAttribute("openReportCount")
    Long openReportCount(@AuthenticationPrincipal MemberPrincipal me) {
        return moderation.isAdmin(me) ? reports.openCount() : null;
    }

    /**
     * 운영자가 아님: 403 오류 화면. 운영자 전용 컨트롤러(신고 처리·대리 탈퇴)가 함께 쓰도록 여기 둔다.
     * sendError 로 컨테이너의 오류 화면에 넘긴다(@ResponseStatus + void 는 빈 본문이 나간다).
     */
    @ExceptionHandler(AdminOnlyException.class)
    void forbidden(HttpServletResponse response) throws IOException {
        response.sendError(HttpServletResponse.SC_FORBIDDEN);
    }
}
