package kr.devcourse.chzzk.report;

/** 신고 사유(SPEC-ugc-moderation.md 가정 1). 신고 화면이 이 순서대로 고르기로 보여 준다. */
public enum ReportReason {
    SPAM("스팸·광고"),
    HATE("혐오·괴롭힘"),
    SEXUAL("성적인 콘텐츠"),
    VIOLENCE("폭력·위험"),
    OTHER("기타");

    private final String label;

    ReportReason(String label) {
        this.label = label;
    }

    /** 화면에 보이는 이름. */
    public String label() {
        return label;
    }
}
