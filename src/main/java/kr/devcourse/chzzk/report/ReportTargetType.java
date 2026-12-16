package kr.devcourse.chzzk.report;

/** 신고 대상의 종류(저장되는 값). 회원 신고는 어느 댓글·방송을 거쳐 왔든 MEMBER 하나로 모인다. */
public enum ReportTargetType {
    COMMENT("댓글"),
    RECORDED("다시 보기"),
    LIVE("라이브 방송"),
    MEMBER("회원");

    private final String label;

    ReportTargetType(String label) {
        this.label = label;
    }

    /** 화면에 보이는 이름. */
    public String label() {
        return label;
    }
}
