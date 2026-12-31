package kr.devcourse.chzzk.live;

import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Map;
import kr.devcourse.chzzk.member.InactiveMemberException;
import kr.devcourse.chzzk.member.MemberLockTimeoutException;
import kr.devcourse.chzzk.member.MemberPrincipal;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.server.ResponseStatusException;

/** 라이브 방송 시작·송출 화면·시청 화면. 시작·종료·삭제는 로그인한 회원(소유자)만 할 수 있다. 로그인 여부는 서버가 검사한다. */
@Controller
public class LiveBroadcastController {

    private final LiveBroadcastService live;
    private final IceServers iceServers;

    LiveBroadcastController(LiveBroadcastService live, IceServers iceServers) {
        this.live = live;
        this.iceServers = iceServers;
    }

    public record StartRequest(String title) {
    }

    @GetMapping("/live/new")
    public String broadcastScreen() {
        return "live/new";
    }

    /** 시청 화면. historyPage 는 내 라이브 기록의 몇 쪽에서 왔는지로, 삭제 폼이 되돌려 보내 지운 뒤 그 쪽으로 돌아가게 한다(#146). */
    @GetMapping("/live/{id}")
    public String watch(@PathVariable Long id, @RequestParam(required = false) String historyPage, Model model) {
        model.addAttribute("historyPage", LiveHistoryController.pageNumber(historyPage));
        model.addAttribute("live", live.find(id).orElseThrow(LiveNotFoundException::new));
        return "live/watch";
    }

    /** 방송 중인지 알려 주는 공개 상태. 화면 마크업과 무관하게 재접속하는 브라우저 스크립트가 쓴다. 없는 라이브는 404. */
    @GetMapping("/live/{id}/status")
    @ResponseBody
    public Map<String, Boolean> status(@PathVariable Long id) {
        return Map.of("onAir", live.find(id).orElseThrow(LiveNotFoundException::new).isOnAir());
    }

    /**
     * 이 라이브의 영상 연결에 쓸 ICE 서버(STUN, 설정했으면 TURN). 시청은 비로그인도 되므로 공개지만,
     * 중계는 요금이 드는 자원이라 방송 중일 때만 준다: 없는 라이브는 404, 끝난 라이브는 409.
     * TURN 자격 증명은 잠깐만 유효하므로 저장되면 안 된다(Spring Security 기본 헤더가 no-store 를 붙인다).
     */
    @GetMapping("/live/{id}/ice-servers")
    @ResponseBody
    IceServers.Answer iceServers(@PathVariable Long id) {
        requireOnAir(id);
        IceServers.Answer answer = iceServers.forLive(id);
        try {
            // 위와 같은 확인이지만 지우면 안 된다: 발급하는 몇 초 사이 방송이 끝났으면 자격 증명을 내주지 않는다.
            // 종료 알림이 발급보다 먼저 지나갔으면 무효로 만들 기회도 없으므로 여기서 직접 무효로 만든다
            requireOnAir(id);
        } catch (LiveNotFoundException | LiveConflictException e) {
            iceServers.liveEnded(id);
            throw e;
        }
        return answer;
    }

    private void requireOnAir(Long id) {
        if (!live.find(id).orElseThrow(LiveNotFoundException::new).isOnAir()) {
            throw new LiveConflictException("이미 끝난 라이브예요. 목록에서 다른 방송을 골라 주세요.");
        }
    }

    @PostMapping("/live")
    @ResponseBody
    public LiveBroadcastService.StartedLive start(@RequestBody StartRequest request,
                                                  @AuthenticationPrincipal MemberPrincipal me) {
        return live.start(request.title(), requireLogin(me).memberId());
    }

    @PostMapping("/live/{id}/end")
    @ResponseBody
    public void end(@PathVariable Long id, @AuthenticationPrincipal MemberPrincipal me) {
        live.end(id, requireLogin(me).memberId());
    }

    /**
     * 소유자가 끝난 라이브를 지운다(방송 중이면 409). 지운 뒤에는 내 라이브 기록으로 돌려보낸다:
     * 웹 목록이 끝난 라이브를 숨겨서(#136) 소유자는 내 라이브 기록에서 들어와 지우기 때문이다(#144).
     * 보던 쪽(historyPage)이 있으면 그 쪽으로 간다. 그 쪽이 비었으면 기록 화면이 마지막 쪽을 보여 준다(#146).
     */
    @PostMapping("/live/{id}/delete")
    public String delete(@PathVariable Long id, @RequestParam(required = false) String historyPage,
                         @AuthenticationPrincipal MemberPrincipal me) {
        live.delete(id, requireLogin(me).memberId());
        // 받은 글이 아니라 숫자로 읽은 값만 주소에 붙인다
        int page = LiveHistoryController.pageNumber(historyPage);
        return "redirect:/account/lives?deleted" + (page > 1 ? "&page=" + page : "");
    }

    private static MemberPrincipal requireLogin(MemberPrincipal me) {
        if (me == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }
        return me;
    }

    @ExceptionHandler(InvalidLiveStartException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    @ResponseBody
    public Map<String, String> rejectStart(InvalidLiveStartException e) {
        return Map.of("error", e.getMessage());
    }

    /** 요청을 처리하는 사이 탈퇴·정지된 회원(#127): 비로그인과 같은 401. 남은 세션은 다음 요청에서 DeletedMemberFilter 가 끊는다. */
    @ExceptionHandler(InactiveMemberException.class)
    @ResponseStatus(HttpStatus.UNAUTHORIZED)
    @ResponseBody
    public Map<String, String> rejectInactive(InactiveMemberException e) {
        return Map.of("error", e.getMessage());
    }

    /** 같은 회원의 다른 처리를 기다리다 시간 초과(#179): 503. 방송 시작 화면의 스크립트가 error 문구를 그대로 보여 준다. */
    @ExceptionHandler(MemberLockTimeoutException.class)
    @ResponseStatus(HttpStatus.SERVICE_UNAVAILABLE)
    @ResponseBody
    public Map<String, String> rejectLockTimeout(MemberLockTimeoutException e) {
        return Map.of("error", e.getMessage());
    }

    /**
     * 없는 라이브 방송: 404 오류 화면(error.html, 앱이면 "앱 목록으로" 막대)으로 보낸다. @ResponseStatus + void 는 setStatus 만 해서
     * 컨테이너가 /error 로 넘기지 않고 빈 본문이 나가므로 sendError 를 쓴다(#58). JSON 요청은 BasicErrorController 가 JSON 으로 답한다.
     */
    @ExceptionHandler(LiveNotFoundException.class)
    public void notFound(HttpServletResponse response) throws IOException {
        response.sendError(HttpServletResponse.SC_NOT_FOUND);
    }

    /** 소유자가 아님: 403 오류 화면으로 보낸다. sendError 를 쓰는 이유는 위 notFound 와 같다. */
    @ExceptionHandler(NotLiveOwnerException.class)
    public void forbidden(HttpServletResponse response) throws IOException {
        response.sendError(HttpServletResponse.SC_FORBIDDEN);
    }

    @ExceptionHandler(LiveConflictException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    @ResponseBody
    public Map<String, String> conflict(LiveConflictException e) {
        return Map.of("error", e.getMessage());
    }
}
