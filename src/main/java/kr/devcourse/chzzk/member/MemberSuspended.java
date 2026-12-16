package kr.devcourse.chzzk.member;

/**
 * 회원의 이용이 정지됐다는 이벤트(SPEC-ugc-moderation.md 가정 7). 정지를 기록한 같은 트랜잭션에서 발행한다.
 * 라이브 모듈이 동기 {@code @EventListener}로 받아 그 회원의 방송 중인 라이브를 끝낸다. 회원 모듈이 라이브 서비스를 직접 부르면
 * 이미 member 를 아는 live 와 순환 의존이 생기므로, 탈퇴({@link MemberDeleting})와 같은 방식으로 이벤트로 알린다.
 * 리스너가 예외를 내면 정지도 함께 되돌려진다. 이미 정지된 회원을 다시 정지해도 다시 발행되므로(경쟁으로 남은 방송을 정리하려고),
 * 리스너는 여러 번 받아도 결과가 같게(멱등) 만든다.
 *
 * @param memberId 정지된 회원
 */
public record MemberSuspended(Long memberId) {
}
