package kr.devcourse.chzzk.live;

import java.time.Instant;
import kr.devcourse.chzzk.member.MemberPrincipal;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * 내 라이브 기록 화면(#144). 로그인한 회원이 한 끝난 라이브를 최신순으로 보여 주고, 각 라이브의 시청 화면으로 보낸다.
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

    /** 로그인한 회원의 끝난 라이브 목록. */
    @GetMapping("/account/lives")
    String history(@AuthenticationPrincipal MemberPrincipal me, Model model) {
        if (me == null) {
            return "redirect:/login";
        }
        model.addAttribute("endedLives", live.endedListOf(me.memberId()).stream()
                .map(b -> new EndedLiveView(b.getId(), b.getTitle(), b.getStartedAt(), b.getEndedAt()))
                .toList());
        return "live/history";
    }
}
