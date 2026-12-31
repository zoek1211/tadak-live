package kr.devcourse.chzzk.report;

import kr.devcourse.chzzk.member.AccountDeletionService;
import kr.devcourse.chzzk.member.AccountDeletionSettings;
import kr.devcourse.chzzk.member.Member;
import kr.devcourse.chzzk.member.MemberLockTimeoutException;
import kr.devcourse.chzzk.member.MemberPrincipal;
import kr.devcourse.chzzk.member.MemberService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * 운영자 대리 탈퇴(SPEC-ugc-moderation.md 가정 7). 이용이 정지된 회원은 로그인할 수 없어 스스로 탈퇴할 수 없으므로,
 * 이메일로 탈퇴를 요청하면 운영자가 신고 처리 화면 아래의 폼으로 대신 처리한다.
 *
 * <p>비밀번호 확인 없이 탈퇴시키는 유일한 진입점이다({@link AccountDeletionService#execute}). 그래서 두 겹으로 좁힌다:
 * 운영자만 부를 수 있고, <b>정지된 회원만</b> 대상이다(정지되지 않은 회원은 스스로 탈퇴할 수 있다).
 * 탈퇴 기능 스위치가 꺼져 있으면 이 입구도 닫힌다(모든 탈퇴 입구가 같은 스위치를 본다).
 * 요청 메일에는 회원 번호가 아니라 로그인 아이디가 오므로 아이디로 찾는다. 처리하면 실행 기록에 운영자와 대상의 회원 번호를 남긴다.
 */
@Controller
class AdminMemberController {

    private static final Logger log = LoggerFactory.getLogger(AdminMemberController.class);

    private final ModerationProperties moderation;
    private final MemberService members;
    private final AccountDeletionService accountDeletion;
    private final ReportService reports;
    private final AccountDeletionSettings deletion;

    AdminMemberController(ModerationProperties moderation, MemberService members, AccountDeletionService accountDeletion,
                          ReportService reports, AccountDeletionSettings deletion) {
        this.deletion = deletion;
        this.moderation = moderation;
        this.members = members;
        this.accountDeletion = accountDeletion;
        this.reports = reports;
    }

    /**
     * 정지된 회원을 대신 탈퇴시킨다. 탈퇴 처리(익명화, 방송·댓글·신고 정리)는 본인 탈퇴와 같은 경로다.
     *
     * @param loginId 탈퇴시킬 회원의 로그인 아이디
     * @param confirm "되돌릴 수 없음을 확인했습니다" 체크 여부. 화면의 required 는 우회할 수 있어 여기서 다시 확인한다
     */
    @PostMapping("/admin/members/delete")
    String delete(@RequestParam(required = false) String loginId, @RequestParam(defaultValue = "false") boolean confirm,
                  @AuthenticationPrincipal MemberPrincipal me) {
        // 운영자 검사가 맨 먼저다: 운영자가 아닌 요청에는 그 아이디의 회원이 있는지조차 알려 주지 않는다
        moderation.requireAdmin(me);
        // 탈퇴 스위치(chzzk.account.deletion-enabled)를 이 입구도 따른다. 탈퇴 처리에 문제가 생겨 스위치를 내렸는데
        // 이 폼으로 같은 탈퇴 경로가 돌면 스위치가 무의미하다. 게다가 이쪽은 비밀번호 확인도 없고 되돌릴 수 없다
        if (!deletion.enabled()) {
            throw new InvalidProxyDeletionException("탈퇴 기능이 꺼져 있어 대리 탈퇴를 처리할 수 없습니다. 기능을 다시 켠 뒤 처리해 주세요.");
        }
        if (!confirm) {
            throw new InvalidProxyDeletionException("되돌릴 수 없는 처리입니다. 확인란에 체크해 주세요.");
        }
        // 탈퇴한 회원의 아이디(deleted-…)를 넣은 경우도 없는 회원으로 답한다
        Member member = members.findByLoginId(loginId == null ? "" : loginId.strip())
                .filter(found -> !found.isDeleted())
                .orElseThrow(() -> new InvalidProxyDeletionException("그 아이디의 회원이 없습니다."));
        if (!member.isSuspended()) {
            throw new InvalidProxyDeletionException("정지된 회원만 대리 탈퇴할 수 있습니다. 정지되지 않은 회원은 계정 화면에서 스스로 탈퇴합니다.");
        }
        accountDeletion.execute(member.getId());
        // 감사 기록: 비밀번호 확인 없이 계정을 지우는 유일한 길이라, 누가 언제 누구를 처리했는지 남긴다.
        // 탈퇴하면 회원 행에서 정지 시각까지 지워지므로 이 한 줄이 유일한 흔적이다. 번호만 남긴다: 아이디·닉네임은 탈퇴로 지운 정보다
        log.info("대리 탈퇴: 운영자 회원 번호={}, 대상 회원 번호={}", me.memberId(), member.getId());
        return "redirect:/admin/reports?memberDeleted";
    }

    /** 처리할 수 없는 대리 탈퇴 요청: 신고 처리 화면을 다시 보여 주며 폼 옆에 이유를 알린다. */
    @ExceptionHandler(InvalidProxyDeletionException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    String invalid(InvalidProxyDeletionException e, Model model) {
        model.addAttribute("memberError", e.getMessage());
        model.addAttribute("reports", reports.open());
        return "moderation/admin-reports";
    }

    /** 그 회원의 다른 처리를 기다리다 시간 초과(#179): 탈퇴시키지 않았으므로 같은 화면의 폼 옆에 503 으로 알린다. */
    @ExceptionHandler(MemberLockTimeoutException.class)
    @ResponseStatus(HttpStatus.SERVICE_UNAVAILABLE)
    String lockTimeout(MemberLockTimeoutException e, Model model) {
        model.addAttribute("memberError", e.getMessage());
        model.addAttribute("reports", reports.open());
        return "moderation/admin-reports";
    }
}
