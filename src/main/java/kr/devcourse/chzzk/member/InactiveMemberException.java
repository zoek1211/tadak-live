package kr.devcourse.chzzk.member;

/**
 * 탈퇴했거나 이용이 정지된 회원의 이름으로 방송을 만들려 함. 로그인할 때는 정상이었지만 요청을 처리하는 사이에 탈퇴·정지된 경우다(#127).
 * 남은 세션을 끊는 {@link DeletedMemberFilter} 와 같은 뜻이므로, 컨트롤러는 로그인이 필요할 때처럼 답한다(화면은 로그인 화면, fetch 는 401).
 */
public class InactiveMemberException extends RuntimeException {

    InactiveMemberException() {
        super("이용할 수 없는 회원입니다. 다시 로그인해 주세요.");
    }
}
