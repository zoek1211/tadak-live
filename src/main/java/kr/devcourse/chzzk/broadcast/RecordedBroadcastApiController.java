package kr.devcourse.chzzk.broadcast;

import kr.devcourse.chzzk.member.MemberPrincipal;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * 앱 플레이어가 내 다시 보기의 제목을 고치고 지울 때 쓰는 API(#202). 계약: SPEC-broadcast-api.md
 *
 * <p>앱 화면은 서버와 다른 출처라 쿠키를 싣지 못해, 앱의 Rust 쪽이 웹뷰 쿠키를 실어 부른다. 그쪽은 리다이렉트를 따르지 않으므로
 * 실패는 로그인 화면 이동이 아니라 상태 코드로만 답한다. 지우는 규칙은 웹 화면과 같은 서비스가 맡는다.
 */
@RestController
class RecordedBroadcastApiController {

    private final RecordedBroadcastService broadcasts;

    RecordedBroadcastApiController(RecordedBroadcastService broadcasts) {
        this.broadcasts = broadcasts;
    }

    /** 요청한 회원의 것인지만 담는다. 소유자의 회원 번호는 내보내지 않는다. */
    record Ownership(boolean ownedByMe) {
    }

    /** 삭제 버튼을 보일지 정하는 화면 표시용 답. 비로그인이면 거짓이다. 권한은 삭제할 때 서비스가 다시 검사한다. */
    @GetMapping("/api/broadcasts/{id}/ownership")
    ResponseEntity<Ownership> ownership(@AuthenticationPrincipal MemberPrincipal me, @PathVariable Long id) {
        boolean ownedByMe = me != null && broadcasts.find(id).isOwnedBy(me.memberId());
        // 같은 주소라도 묻는 사람마다 답이 다르다
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new Ownership(ownedByMe));
    }

    /** 소유자가 지운다. 204 지움, 401 비로그인, 403 소유자가 아님, 404 없음(이미 지움). */
    @DeleteMapping("/api/broadcasts/{id}")
    ResponseEntity<Void> delete(@AuthenticationPrincipal MemberPrincipal me, @PathVariable Long id) {
        if (me == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        broadcasts.delete(id, me.memberId());
        return ResponseEntity.noContent().build();
    }

    /** 새 제목. */
    record Title(String title) {
    }

    /** 소유자가 제목을 고친다. 저장한 제목(앞뒤 공백을 다듬은 것)을 돌려준다. 400 규칙 위반, 401 비로그인, 403 소유자가 아님, 404 없음. */
    @PatchMapping("/api/broadcasts/{id}")
    ResponseEntity<Title> rename(@AuthenticationPrincipal MemberPrincipal me, @PathVariable Long id,
                                 @RequestBody Title request) {
        if (me == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        broadcasts.rename(id, me.memberId(), request.title());
        return ResponseEntity.ok(new Title(broadcasts.find(id).getTitle()));
    }

    /** 제목 규칙 위반(금지어 포함): 400. 앱이 그대로 보일 이유를 detail 에 담는다. */
    @ExceptionHandler(InvalidRegistrationException.class)
    ProblemDetail invalidTitle(InvalidRegistrationException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.getMessage());
    }

    /** 없는 녹화방송: 404. 화면용 안내 HTML 대신 본문 없이 답한다. */
    @ExceptionHandler(RecordedBroadcastNotFoundException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    void notFound() {
    }

    /** 소유자가 아님: 403. */
    @ExceptionHandler(NotRecordedBroadcastOwnerException.class)
    @ResponseStatus(HttpStatus.FORBIDDEN)
    void notOwner() {
    }
}
