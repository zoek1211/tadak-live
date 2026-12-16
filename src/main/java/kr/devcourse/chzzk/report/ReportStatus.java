package kr.devcourse.chzzk.report;

/** 신고의 처리 상태. OPEN 만 "처리 안 된 신고"이고 나머지는 닫힌 이유다. */
public enum ReportStatus {
    /** 아직 운영자가 처리하지 않음. */
    OPEN,
    /** 운영자가 신고된 콘텐츠를 지움. */
    CONTENT_DELETED,
    /** 운영자가 신고된 회원의 이용을 정지함. */
    MEMBER_SUSPENDED,
    /** 운영자가 문제 없다고 판단함. */
    DISMISSED,
    /** 처리하기 전에 대상이 사라짐(작성자가 지웠거나 회원이 탈퇴). */
    TARGET_GONE
}
