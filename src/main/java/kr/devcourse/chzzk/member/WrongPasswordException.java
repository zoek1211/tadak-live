package kr.devcourse.chzzk.member;

/** 탈퇴할 때 다시 넣은 비밀번호가 맞지 않음. 아무것도 바꾸지 않았다. */
public class WrongPasswordException extends RuntimeException {

    WrongPasswordException() {
        super("비밀번호가 올바르지 않습니다.");
    }
}
