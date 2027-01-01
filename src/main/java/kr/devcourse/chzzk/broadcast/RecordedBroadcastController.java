package kr.devcourse.chzzk.broadcast;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import kr.devcourse.chzzk.appclient.AppClient;
import kr.devcourse.chzzk.member.InactiveMemberException;
import kr.devcourse.chzzk.member.MemberLockTimeoutException;
import kr.devcourse.chzzk.member.MemberPrincipal;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.util.unit.DataSize;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.multipart.MultipartFile;

/** 녹화방송 등록·상세·수정·삭제 화면. 등록·수정·삭제는 로그인 회원, 수정·삭제는 소유자만(규칙은 서비스가 검사). */
@Controller
public class RecordedBroadcastController {

    private final RecordedBroadcastService broadcasts;
    /** 올릴 수 있는 파일 크기. 넘는 파일은 서버까지 오지 못하므로, 화면이 보내기 전에 알려 주도록 내려 준다. */
    private final DataSize maxUploadSize;

    public RecordedBroadcastController(RecordedBroadcastService broadcasts,
                                       @Value("${spring.servlet.multipart.max-file-size}") DataSize maxUploadSize) {
        this.broadcasts = broadcasts;
        this.maxUploadSize = maxUploadSize;
    }

    @GetMapping("/broadcasts/new")
    public String registerForm(Model model) {
        model.addAttribute("maxUploadBytes", maxUploadSize.toBytes());
        return "broadcasts/new";
    }

    @PostMapping("/broadcasts")
    public String register(@AuthenticationPrincipal MemberPrincipal me,
                           @RequestParam String title,
                           @RequestParam(required = false) String videoUrl,
                           @RequestParam(required = false) MultipartFile videoFile) throws IOException {
        RecordedBroadcastService.Upload upload = videoFile == null || videoFile.isEmpty() ? null
                : new RecordedBroadcastService.Upload(videoFile.getInputStream(), videoFile.getOriginalFilename());
        RecordedBroadcast saved = broadcasts.register(me.memberId(), title, videoUrl, upload);
        return "redirect:/broadcasts/" + saved.getId();
    }

    @GetMapping("/broadcasts/{id}/edit")
    public String editForm(@AuthenticationPrincipal MemberPrincipal me, @PathVariable Long id, Model model) {
        model.addAttribute("broadcast", broadcasts.findOwned(id, me.memberId()));
        return "broadcasts/edit";
    }

    @PostMapping("/broadcasts/{id}/edit")
    public String edit(@AuthenticationPrincipal MemberPrincipal me, @PathVariable Long id,
                       @RequestParam String title) {
        try {
            broadcasts.rename(id, me.memberId(), title);
        } catch (InvalidRegistrationException e) {
            throw new InvalidRenameException(id, e.getMessage());
        }
        return "redirect:/broadcasts/" + id;
    }

    /** 지우고 목록으로 보낸다. 앱 목록이 있는 앱이면 웹 목록 대신 앱 목록으로 간다: 앱 안에 목록이 두 개 생기지 않게. */
    @PostMapping("/broadcasts/{id}/delete")
    public String delete(@AuthenticationPrincipal MemberPrincipal me, @PathVariable Long id,
                         @RequestAttribute(required = false) AppClient appClient) {
        broadcasts.delete(id, me.memberId());
        if (appClient != null && appClient.getHomeUrl() != null) {
            return "broadcasts/deleted";
        }
        return "redirect:/broadcasts";
    }

    @GetMapping("/broadcasts/{id}")
    public String detail(@AuthenticationPrincipal MemberPrincipal me, @PathVariable Long id, Model model) {
        RecordedBroadcast broadcast = broadcasts.find(id);
        model.addAttribute("broadcast", broadcast);
        model.addAttribute("ownedByMe", me != null && broadcast.isOwnedBy(me.memberId()));
        return "broadcasts/detail";
    }

    /** 등록 규칙 위반: 입력값을 채운 채 등록 화면을 다시 보여 준다. */
    @ExceptionHandler(InvalidRegistrationException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public String rejectRegistration(InvalidRegistrationException e, HttpServletRequest request, Model model) {
        return registrationFormAgain(e, request, model);
    }

    /** 같은 회원의 다른 처리를 기다리다 시간 초과(#179): 입력값을 채운 등록 화면에 503 과 안내를 보인다. 올린 파일은 서비스가 이미 지웠다. */
    @ExceptionHandler(MemberLockTimeoutException.class)
    @ResponseStatus(HttpStatus.SERVICE_UNAVAILABLE)
    public String rejectLockTimeout(MemberLockTimeoutException e, HttpServletRequest request, Model model) {
        return registrationFormAgain(e, request, model);
    }

    /** 실패한 이유와 함께 등록 화면을 다시 그린다. 파일 칸은 브라우저가 채우지 못하게 막아 다시 골라야 한다. */
    private String registrationFormAgain(RuntimeException e, HttpServletRequest request, Model model) {
        model.addAttribute("maxUploadBytes", maxUploadSize.toBytes());
        model.addAttribute("error", e.getMessage());
        model.addAttribute("title", request.getParameter("title"));
        model.addAttribute("videoUrl", request.getParameter("videoUrl"));
        return "broadcasts/new";
    }

    /** 요청을 처리하는 사이 탈퇴·정지된 회원(#127): 비로그인과 같이 로그인 화면으로 보낸다. 남은 세션은 그 요청에서 DeletedMemberFilter 가 끊는다. */
    @ExceptionHandler(InactiveMemberException.class)
    public String rejectInactive() {
        return "redirect:/login";
    }

    /** 수정 규칙 위반: 수정 화면을 다시 보여 준다. */
    @ExceptionHandler(InvalidRenameException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public String rejectRename(InvalidRenameException e, HttpServletRequest request, Model model) {
        model.addAttribute("error", e.getMessage());
        model.addAttribute("title", request.getParameter("title"));
        model.addAttribute("broadcast", broadcasts.find(e.broadcastId()));
        return "broadcasts/edit";
    }

    /**
     * 없는 녹화방송: 404 오류 화면(error.html, 앱이면 "앱 목록으로" 막대)으로 보낸다. @ResponseStatus + void 는 setStatus 만 해서
     * 컨테이너가 /error 로 넘기지 않고 빈 본문이 나가므로 sendError 를 쓴다(#58). JSON 요청은 BasicErrorController 가 JSON 으로 답한다.
     */
    @ExceptionHandler(RecordedBroadcastNotFoundException.class)
    public void notFound(HttpServletResponse response) throws IOException {
        response.sendError(HttpServletResponse.SC_NOT_FOUND);
    }

    /** 소유자가 아님: 403 오류 화면으로 보낸다. sendError 를 쓰는 이유는 위 notFound 와 같다. */
    @ExceptionHandler(NotRecordedBroadcastOwnerException.class)
    public void forbidden(HttpServletResponse response) throws IOException {
        response.sendError(HttpServletResponse.SC_FORBIDDEN);
    }
}
