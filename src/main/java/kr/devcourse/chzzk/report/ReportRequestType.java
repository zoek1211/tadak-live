package kr.devcourse.chzzk.report;

/**
 * 신고 화면이 주소로 받는 종류({@code /reports/new?type=…&id=…}). 회원의 DB 번호를 화면에 내보내지 않으려고(CODING_STANDARDS "화면"),
 * 회원 신고는 회원 번호 대신 댓글·방송 번호를 받고 서버가 작성자·소유자를 찾는다(SPEC-ugc-moderation.md 가정 2).
 * 그래서 저장되는 종류({@link ReportTargetType})보다 가짓수가 많다.
 */
public enum ReportRequestType {
    /** 댓글. id 는 댓글 번호. */
    COMMENT,
    /** 녹화방송. id 는 녹화방송 번호. */
    RECORDED,
    /** 라이브 방송. id 는 라이브 방송 번호. */
    LIVE,
    /** 댓글을 쓴 회원. id 는 댓글 번호. */
    COMMENT_AUTHOR,
    /** 녹화방송을 올린 회원. id 는 녹화방송 번호(패키지 이름처럼 broadcast = 녹화방송). */
    BROADCAST_OWNER,
    /** 라이브 방송을 하는 회원. id 는 라이브 방송 번호. 녹화방송과 번호가 따로 매겨져 종류를 나눈다. */
    LIVE_OWNER
}
