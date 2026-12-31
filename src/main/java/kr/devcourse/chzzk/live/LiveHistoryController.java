package kr.devcourse.chzzk.live;

import java.time.Instant;
import kr.devcourse.chzzk.member.MemberPrincipal;
import org.springframework.data.domain.Slice;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * 내 라이브 기록 화면(#144). 로그인한 회원이 한 끝난 라이브를 최신순으로 한 쪽씩(#146) 보여 주고, 각 라이브의 시청 화면으로 보낸다.
 * 웹 방송 목록은 끝난 라이브를 숨기므로(#136) 방송자가 자기 라이브를 찾아 지울 수 있는 곳이 여기다. 삭제는 시청 화면의 기존 폼을 쓴다.
 * 주소는 내 정보 아래(/account/lives)지만 라이브 모듈에 둔다: member 는 live 를 import 하지 않는다(CODING_STANDARDS 모듈 경계).
 * 로그인은 SecurityConfig 의 /account/** 규칙이 요구한다(비로그인은 로그인 화면으로). 규칙이 바뀌어도 500 이 나지 않게
 * 컨트롤러도 한 번 더 확인한다(심층 방어). HTML 화면이라 401 이 아니라 로그인 화면으로 보낸다(CODING_STANDARDS 권한).
 */
@Controller
class LiveHistoryController {

    /** 화면에 보이는 값만 담는다. 엔티티를 넘기지 않아 소유자(회원) 연관을 화면이 건드리지 않게 한다. */
    record EndedLiveView(Long id, String title, Instant startedAt, Instant endedAt) {
    }

    private final LiveBroadcastService live;

    LiveHistoryController(LiveBroadcastService live) {
        this.live = live;
    }

    /**
     * 주소로 받은 쪽 번호(1부터)를 읽는다. 없거나 숫자가 아니거나 1보다 작으면 첫 쪽(1)이다.
     * int 로 바로 바인딩하면 ?page=abc 가 400 오류 화면이 되는데, 주소를 잘못 고친 사람에게는 첫 쪽이 더 쓸모 있어 글로 받아 읽는다.
     */
    static int pageNumber(String value) {
        try {
            return Math.max(Integer.parseInt(value), 1);
        } catch (NumberFormatException e) {
            // null 도 여기로 온다
            return 1;
        }
    }

    /** 로그인한 회원의 끝난 라이브 목록 한 쪽. 내용이 있는 쪽보다 뒤를 열면 마지막 쪽을 보여 준다. */
    @GetMapping("/account/lives")
    String history(@RequestParam(required = false) String page, @AuthenticationPrincipal MemberPrincipal me, Model model) {
        if (me == null) {
            return "redirect:/login";
        }
        Slice<LiveBroadcast> found = live.endedPageOf(me.memberId(), pageNumber(page) - 1);
        // 요청한 쪽이 아니라 실제로 보여 주는 쪽(빈 쪽이면 마지막 쪽으로 바뀐다)
        model.addAttribute("page", found.getNumber() + 1);
        model.addAttribute("hasNext", found.hasNext());
        model.addAttribute("endedLives", found.stream()
                .map(b -> new EndedLiveView(b.getId(), b.getTitle(), b.getStartedAt(), b.getEndedAt()))
                .toList());
        return "live/history";
    }
}
