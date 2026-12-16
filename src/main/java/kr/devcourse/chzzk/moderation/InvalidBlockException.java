package kr.devcourse.chzzk.moderation;

/** 할 수 없는 차단(자기 자신 등). 메시지는 화면에 그대로 보여 준다. */
public class InvalidBlockException extends RuntimeException {

    public InvalidBlockException(String message) {
        super(message);
    }
}
