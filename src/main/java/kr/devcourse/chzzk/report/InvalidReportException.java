package kr.devcourse.chzzk.report;

/** 받을 수 없는 신고: 자기 콘텐츠, 이미 신고한 대상, 사유 없음, 설명이 너무 김. 메시지는 사용자에게 그대로 보여 준다. */
public class InvalidReportException extends RuntimeException {

    public InvalidReportException(String message) {
        super(message);
    }
}
