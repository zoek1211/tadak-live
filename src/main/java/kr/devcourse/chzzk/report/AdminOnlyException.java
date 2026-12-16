package kr.devcourse.chzzk.report;

/** 운영자만 할 수 있는 요청을 운영자가 아닌 회원이 보냈다. */
public class AdminOnlyException extends RuntimeException {
}
