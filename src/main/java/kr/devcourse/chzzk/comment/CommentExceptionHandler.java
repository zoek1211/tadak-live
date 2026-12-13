package kr.devcourse.chzzk.comment;

import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;

/** 댓글 화면 요청과 JSON 요청이 함께 쓰는 오류 응답: 없는 방송·댓글은 404, 작성자가 아니면 403. */
@ControllerAdvice(assignableTypes = {CommentController.class, CommentJsonController.class})
class CommentExceptionHandler {

    /**
     * 없는 방송·댓글: 404 오류 화면(error.html, 앱이면 "앱 목록으로" 막대)으로 보낸다. @ResponseStatus + void 는 setStatus 만 해서
     * 컨테이너가 /error 로 넘기지 않고 빈 본문이 나가므로 sendError 를 쓴다(#58). JSON 요청은 BasicErrorController 가 JSON 으로 답한다.
     */
    @ExceptionHandler({BroadcastNotFoundException.class, CommentNotFoundException.class})
    void notFound(HttpServletResponse response) throws IOException {
        response.sendError(HttpServletResponse.SC_NOT_FOUND);
    }

    /** 작성자가 아님: 403 오류 화면으로 보낸다. sendError 를 쓰는 이유는 위 notFound 와 같다. */
    @ExceptionHandler(NotCommentAuthorException.class)
    void forbidden(HttpServletResponse response) throws IOException {
        response.sendError(HttpServletResponse.SC_FORBIDDEN);
    }
}
