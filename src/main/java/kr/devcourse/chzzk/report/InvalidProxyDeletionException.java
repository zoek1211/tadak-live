package kr.devcourse.chzzk.report;

/** 대리 탈퇴를 처리할 수 없는 요청(탈퇴 기능 꺼짐, 확인 미체크, 없는 아이디, 정지되지 않은 회원). 메시지는 운영자 화면에 그대로 보여 준다. */
public class InvalidProxyDeletionException extends RuntimeException {

    public InvalidProxyDeletionException(String message) {
        super(message);
    }
}
