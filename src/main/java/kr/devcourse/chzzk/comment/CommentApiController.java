package kr.devcourse.chzzk.comment;

import java.util.List;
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
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * 앱의 다시 보기 화면이 댓글을 읽고 쓰는 API. 계약: SPEC-broadcast-api.md
 *
 * <p>앱의 Rust 쪽이 웹뷰 쿠키를 실어 부르고 리다이렉트를 따르지 않으므로, 실패는 상태 코드로만 답한다
 * (RecordedBroadcastApiController 와 같은 방식). 댓글 규칙은 웹 화면과 같은 {@link CommentService} 가 맡는다.
 */
@RestController
class CommentApiController {

    private final CommentService comments;

    CommentApiController(CommentService comments) {
        this.comments = comments;
    }

    /** 댓글 목록과, 댓글 칸을 보일지 정하는 로그인 여부. 둘을 따로 물으면 그사이 로그인이 바뀌어 어긋날 수 있다. */
    record Page(boolean loggedIn, List<CommentService.CommentView> comments) {
    }

    /** 작성·수정할 본문. */
    record Body(String body) {

        /** 본문이 빠진 요청은 빈 댓글과 같게 거절되도록 빈 글자로 본다. */
        String orEmpty() {
            return body == null ? "" : body;
        }
    }

    /** 누구나 읽는다. 로그인했으면 내 댓글(mine)을 표시하고 내가 차단한 회원의 댓글을 뺀다. */
    @GetMapping("/api/broadcasts/{id}/comments")
    ResponseEntity<Page> list(@PathVariable Long id, @AuthenticationPrincipal MemberPrincipal me) {
        Long viewerId = me == null ? null : me.memberId();
        Page page = new Page(me != null, comments.listExisting(BroadcastKind.RECORDED, id, viewerId));
        // 같은 주소라도 묻는 사람마다 답이 다르다
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(page);
    }

    /** 댓글을 단다. 204 달았음, 400 규칙 위반, 401 비로그인, 404 없는 방송. */
    @PostMapping("/api/broadcasts/{id}/comments")
    ResponseEntity<Void> write(@PathVariable Long id, @RequestBody Body request,
                               @AuthenticationPrincipal MemberPrincipal me) {
        if (me == null) {
            return unauthorized();
        }
        comments.add(BroadcastKind.RECORDED, id, me.memberId(), request.orEmpty());
        return ResponseEntity.noContent().build();
    }

    /** 내 댓글을 고친다. 204 고쳤음, 400 규칙 위반, 401 비로그인, 403 남의 댓글, 404 없는 댓글. */
    @PatchMapping("/api/comments/{id}")
    ResponseEntity<Void> edit(@PathVariable Long id, @RequestBody Body request,
                              @AuthenticationPrincipal MemberPrincipal me) {
        if (me == null) {
            return unauthorized();
        }
        comments.edit(id, me.memberId(), request.orEmpty());
        return ResponseEntity.noContent().build();
    }

    /** 내 댓글을 지운다. 204 지웠음, 401 비로그인, 403 남의 댓글, 404 없는 댓글(이미 지움). */
    @DeleteMapping("/api/comments/{id}")
    ResponseEntity<Void> delete(@PathVariable Long id, @AuthenticationPrincipal MemberPrincipal me) {
        if (me == null) {
            return unauthorized();
        }
        comments.delete(id, me.memberId());
        return ResponseEntity.noContent().build();
    }

    private static ResponseEntity<Void> unauthorized() {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
    }

    /** 본문 규칙 위반: 400. 앱이 그대로 보일 이유를 detail 에 담는다. */
    @ExceptionHandler(InvalidCommentException.class)
    ProblemDetail invalid(InvalidCommentException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.getMessage());
    }

    /** 없는 방송·댓글: 404. 화면용 안내 HTML 대신 본문 없이 답한다. */
    @ExceptionHandler({BroadcastNotFoundException.class, CommentNotFoundException.class})
    @ResponseStatus(HttpStatus.NOT_FOUND)
    void notFound() {
    }

    /** 남의 댓글: 403. */
    @ExceptionHandler(NotCommentAuthorException.class)
    @ResponseStatus(HttpStatus.FORBIDDEN)
    void notAuthor() {
    }
}
