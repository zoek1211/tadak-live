package kr.devcourse.chzzk.report;

/**
 * 신고의 처리 상태. OPEN 만 "처리 안 된 신고"이고 나머지는 닫힌 이유다.
 *
 * <p>OPEN 이라고 해서 대상이 아직 있다는 뜻은 아니다. 작성자가 댓글·방송을 스스로 지우거나 탈퇴로 함께 지워져도
 * 그 신고는 OPEN 으로 남는다(지울 때마다 신고를 따라가 닫지 않는다). 운영자 화면이 그런 신고를 "이미 삭제됨"으로 보여 주고,
 * 운영자가 닫을 때 TARGET_GONE 이 된다(SPEC-ugc-moderation.md 가정 7).
 */
public enum ReportStatus {
    /** 아직 운영자가 처리하지 않음. */
    OPEN,
    /** 운영자가 신고된 콘텐츠를 지움. */
    CONTENT_DELETED,
    /** 운영자가 신고된 회원의 이용을 정지함. */
    MEMBER_SUSPENDED,
    /** 운영자가 문제 없다고 판단함. */
    DISMISSED,
    /**
     * 대상이 사라져 처리할 것이 없음. 두 경우에 이 값이 된다: 신고당한 회원이 탈퇴할 때(회원 신고를 그 자리에서 닫는다),
     * 그리고 운영자가 처리하려고 보니 댓글·방송이 이미 지워져 있을 때.
     */
    TARGET_GONE
}
