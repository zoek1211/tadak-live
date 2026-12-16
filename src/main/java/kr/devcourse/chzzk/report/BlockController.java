package kr.devcourse.chzzk.report;

import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import kr.devcourse.chzzk.member.MemberPrincipal;
import kr.devcourse.chzzk.moderation.BlockService;
import kr.devcourse.chzzk.moderation.InvalidBlockException;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * 회원 차단과 해제 화면(SPEC-ugc-moderation.md 가정 2·3). 로그인은 보안 설정이 막는다(비로그인이면 로그인 화면으로).
 *
 * <p>차단 저장은 아래 층(moderation 의 {@link BlockService})이 하지만 화면은 이 층에 있다: "지금 로그인한 회원"과
 * "이 댓글·방송의 주인"을 알아야 하는데, 아래 층은 회원·댓글·방송 모듈을 알 수 없다(순환 의존).
 * 회원 번호를 화면에 내보내지 않으므로 차단은 댓글·방송 번호로 받고, 해제는 차단 행 번호로 받는다.
 */
@Controller
class BlockController {

    private final ReportService reports;
    private final BlockService blocks;

    BlockController(ReportService reports, BlockService blocks) {
        this.reports = reports;
        this.blocks = blocks;
    }

    /** 차단 확인 화면: 누구를 차단하는지, 차단하면 무엇이 달라지는지 보여 준다. 링크(GET)로는 차단되지 않는다. */
    @GetMapping("/blocks/new")
    String confirm(@RequestParam ReportRequestType type, @RequestParam Long id,
                   @AuthenticationPrincipal MemberPrincipal me, Model model) {
        ReportService.Target target = blockable(type, id, me);
        model.addAttribute("target", target);
        model.addAttribute("type", type);
        model.addAttribute("id", id);
        return "moderation/block-new";
    }

    /** 차단한다. 끝나면 보던 화면으로 돌아가 안내를 보여 준다(새로 고침해도 다시 보내지 않게 리다이렉트). */
    @PostMapping("/blocks")
    String block(@RequestParam ReportRequestType type, @RequestParam Long id, @AuthenticationPrincipal MemberPrincipal me) {
        ReportService.Target target = blockable(type, id, me);
        blocks.block(me.memberId(), target.subjectId());
        return "redirect:" + target.returnUrlAfterBlock();
    }

    /**
     * 차단을 해제한다. 내 차단 행이 아니면(없는 번호 포함) 404 이고 아무것도 바뀌지 않는다:
     * "남의 차단이라 안 된다"(403)고 답하면 그 번호의 차단이 있다는 사실을 알려 주게 된다.
     */
    @PostMapping("/blocks/{blockId}/delete")
    String unblock(@PathVariable Long blockId, @AuthenticationPrincipal MemberPrincipal me, HttpServletResponse response)
            throws IOException {
        if (!blocks.unblock(blockId, me.memberId())) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return null;
        }
        return "redirect:/account?unblocked";
    }

    /** 번호가 가리키는 회원을 찾고, 차단할 수 있는 대상인지 본다. 화면과 처리 양쪽에서 같은 검사를 한다. */
    private ReportService.Target blockable(ReportRequestType type, Long id, MemberPrincipal me) {
        ReportService.Target target;
        try {
            target = reports.memberOf(type, id);
        } catch (IllegalArgumentException e) {
            // 화면의 링크는 회원을 가리키는 종류만 보낸다. 주소를 고쳐 콘텐츠 종류(COMMENT 등)를 보낸 경우다
            throw new InvalidBlockException("차단할 수 있는 대상이 아닙니다.");
        }
        if (target.subjectId().equals(me.memberId())) {
            throw new InvalidBlockException("나 자신은 차단할 수 없습니다.");
        }
        return target;
    }

    /** 할 수 없는 차단: 이유와 돌아갈 길만 보여 준다. */
    @ExceptionHandler(InvalidBlockException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    String reject(InvalidBlockException e, Model model) {
        model.addAttribute("error", e.getMessage());
        return "moderation/block-new";
    }

    /** 없는 댓글·방송, 소유자 없는 방송: 404 오류 화면(sendError 로 컨테이너의 오류 화면에 넘긴다). */
    @ExceptionHandler(ReportTargetNotFoundException.class)
    void notFound(HttpServletResponse response) throws IOException {
        response.sendError(HttpServletResponse.SC_NOT_FOUND);
    }
}
