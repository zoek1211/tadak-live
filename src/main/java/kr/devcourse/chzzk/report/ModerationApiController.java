package kr.devcourse.chzzk.report;

import kr.devcourse.chzzk.member.MemberPrincipal;
import kr.devcourse.chzzk.moderation.BlockService;
import kr.devcourse.chzzk.moderation.InvalidBlockException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * 앱의 다시 보기 화면에서 신고하고 차단하는 API. 계약: SPEC-broadcast-api.md
 *
 * <p>웹 화면처럼 회원 번호 대신 댓글·방송 번호를 받는다. 실패는 상태 코드로만 답한다(부르는 앱이 리다이렉트를 따르지 않는다).
 */
@RestController
class ModerationApiController {

    private final ReportService reports;
    private final BlockService blocks;

    ModerationApiController(ReportService reports, BlockService blocks) {
        this.reports = reports;
        this.blocks = blocks;
    }

    /** 신고할 대상과 사유({@link ReportReason} 이름), 선택 설명. */
    record ReportRequest(ReportRequestType type, Long id, String reason, String description) {
    }

    /** 차단할 회원을 가리키는 댓글·방송. */
    record BlockRequest(ReportRequestType type, Long id) {
    }

    /** 신고를 접수한다. 204 접수, 400 받을 수 없음(자기 것, 이미 신고함, 사유 없음), 401 비로그인, 404 없는 대상. */
    @PostMapping("/api/reports")
    ResponseEntity<Void> report(@RequestBody ReportRequest request, @AuthenticationPrincipal MemberPrincipal me) {
        if (me == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        if (request.type() == null || request.id() == null) {
            return ResponseEntity.badRequest().build();
        }
        reports.submit(request.type(), request.id(), me.memberId(), request.reason(), request.description());
        return ResponseEntity.noContent().build();
    }

    /** 회원을 차단한다. 이미 차단했어도 성공이다. 204 차단, 400 차단할 수 없음, 401 비로그인, 404 없는 대상. */
    @PostMapping("/api/blocks")
    ResponseEntity<Void> block(@RequestBody BlockRequest request, @AuthenticationPrincipal MemberPrincipal me) {
        if (me == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        if (request.type() == null || request.id() == null) {
            return ResponseEntity.badRequest().build();
        }
        blocks.block(me.memberId(), reports.blockable(request.type(), request.id(), me.memberId()).subjectId());
        return ResponseEntity.noContent().build();
    }

    /** 받을 수 없는 신고·차단: 400. 앱이 그대로 보일 이유를 detail 에 담는다. */
    @ExceptionHandler({InvalidReportException.class, InvalidBlockException.class})
    ProblemDetail invalid(RuntimeException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.getMessage());
    }

    /** 없는 댓글·방송, 소유자 없는 방송: 404. */
    @ExceptionHandler(ReportTargetNotFoundException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    void notFound() {
    }
}
