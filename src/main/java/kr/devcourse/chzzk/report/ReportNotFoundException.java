package kr.devcourse.chzzk.report;

/** 없는 신고이거나 이미 처리가 끝난 신고(운영자가 같은 신고를 두 번 처리하려 할 때). */
public class ReportNotFoundException extends RuntimeException {
}
