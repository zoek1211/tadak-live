package kr.devcourse.chzzk.report;

import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;

/** 운영자가 아닌 회원이 운영자 전용 요청을 보냈을 때의 403 처리. */
@ControllerAdvice
class AdminAdvice {

    /**
     * 운영자가 아님: 403 오류 화면. 운영자 전용 컨트롤러(신고 처리·대리 탈퇴)가 함께 쓰도록 여기 둔다.
     * sendError 로 컨테이너의 오류 화면에 넘긴다(@ResponseStatus + void 는 빈 본문이 나간다).
     */
    @ExceptionHandler(AdminOnlyException.class)
    void forbidden(HttpServletResponse response) throws IOException {
        response.sendError(HttpServletResponse.SC_FORBIDDEN);
    }
}
