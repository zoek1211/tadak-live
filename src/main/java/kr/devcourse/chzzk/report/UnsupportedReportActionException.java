package kr.devcourse.chzzk.report;

/** 이 신고에는 할 수 없는 처리(예: 회원 신고에 콘텐츠 삭제). 메시지는 운영자에게 그대로 보여 준다. */
public class UnsupportedReportActionException extends RuntimeException {

    public UnsupportedReportActionException(String message) {
        super(message);
    }
}
