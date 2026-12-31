package kr.devcourse.chzzk.member;

/**
 * 회원 행의 잠금을 정해진 시간 안에 얻지 못함(#179). 같은 회원의 탈퇴·정지·방송 만들기가 오래 걸려 순서를 기다리다 포기한 경우다.
 * 아무것도 바뀌지 않았고 잠시 뒤에는 될 수 있으므로, 컨트롤러는 503 과 다시 시도하라는 안내로 답한다(화면은 쓰던 폼, fetch 는 JSON).
 */
public class MemberLockTimeoutException extends RuntimeException {

    /**
     * @param cause DB 가 낸 원래 예외. 디버깅할 때 따라가 볼 수 있게 이어 둘 뿐, 로그에는 찍히지 않는다.
     *              시간 초과의 기록은 {@link MemberRepository#lockById}가 회원 번호와 함께 한 줄로 남긴다
     */
    MemberLockTimeoutException(Throwable cause) {
        super("앞선 요청을 아직 처리하고 있습니다. 잠시 뒤 다시 시도해 주세요.", cause);
    }
}
