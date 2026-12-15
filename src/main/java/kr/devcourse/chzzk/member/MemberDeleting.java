package kr.devcourse.chzzk.member;

/**
 * 회원이 탈퇴하는 중이라는 이벤트(SPEC-account-deletion.md 가정 6). 회원을 익명화하기 직전, 같은 트랜잭션에서 발행한다.
 * 댓글·후원·방송 모듈이 동기 {@code @EventListener}로 받아 자기 데이터를 자기 서비스로 정리한다. 회원 모듈이 그 서비스들을 직접
 * 부르면 이미 member 를 아는 모듈들과 순환 의존이 생기므로 이벤트로 알린다. 리스너 하나라도 예외를 내면 탈퇴 전체가 되돌려진다.
 * ({@code @TransactionalEventListener}는 커밋 뒤에 돌아 되돌릴 수 없으므로 정리에 쓰지 않는다.)
 *
 * @param memberId 탈퇴하는 회원
 */
public record MemberDeleting(Long memberId) {
}
