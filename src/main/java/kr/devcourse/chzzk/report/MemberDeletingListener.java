package kr.devcourse.chzzk.report;

import kr.devcourse.chzzk.member.MemberDeleting;
import kr.devcourse.chzzk.moderation.BlockService;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 회원 탈퇴 때 신고와 차단을 정리한다(SPEC-ugc-moderation.md 가정 10). 회원 모듈은 신고를 모르므로(순환을 피하려고)
 * 탈퇴 이벤트를 이쪽에서 받는다.
 */
@Component
class MemberDeletingListener {

    private final ReportService reports;
    private final BlockService blocks;

    MemberDeletingListener(ReportService reports, BlockService blocks) {
        this.reports = reports;
        this.blocks = blocks;
    }

    /**
     * 탈퇴한 회원이 한 신고는 그 회원의 데이터라 지우고, 그 회원을 향한 신고는 처리할 대상이 없어졌으므로 닫는다.
     * 그 회원의 댓글·방송을 향한 신고는 OPEN 인 채로 둔다: 대상이 지워져 운영자 화면에 "이미 삭제됨"으로 보이고
     * 운영자가 닫는다({@link ReportStatus} 설명 참고).
     *
     * <p>반드시 탈퇴 트랜잭션 안에서 돈다(MANDATORY): 새 트랜잭션을 열면 다른 정리가 실패해 탈퇴가 되돌려져도
     * 이 정리는 되돌려지지 않는다.
     */
    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    void onMemberDeleting(MemberDeleting event) {
        reports.deleteAllBy(event.memberId());
        reports.closeAsGone(ReportTargetType.MEMBER, event.memberId());
        // 차단도 여기서 지운다: 차단 저장소(moderation)는 아래 층이라 회원 모듈의 이벤트 타입을 알 수 없다.
        // 탈퇴한 회원이 한 차단은 그 회원의 데이터이고, 그 회원을 향한 차단은 가릴 대상이 없어졌다(남기면 차단 목록에 "탈퇴한 회원"만 남는다)
        blocks.deleteAllInvolving(event.memberId());
    }
}
