package kr.devcourse.chzzk.list;

import java.util.Set;
import kr.devcourse.chzzk.broadcast.RecordedBroadcastService;
import kr.devcourse.chzzk.live.LiveBroadcastService;
import kr.devcourse.chzzk.member.Member;
import kr.devcourse.chzzk.member.MemberPrincipal;
import kr.devcourse.chzzk.moderation.BlockService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * 방송 목록: 라이브 방송과 녹화방송을 한 화면에 함께 보여 준다. 첫 화면도 이 목록이다.
 * 보는 사람이 차단한 회원의 방송은 뺀다(SPEC-ugc-moderation.md 가정 3). 앱의 목록(공개 API, BroadcastListApiController)은
 * 쿠키가 없어 누가 보는지 모르므로 거르지 못한다(1.0 의 알려진 한계).
 */
@Controller
public class BroadcastListController {

    private final LiveBroadcastService liveBroadcasts;
    private final RecordedBroadcastService recordedBroadcasts;
    private final BlockService blocks;

    public BroadcastListController(LiveBroadcastService liveBroadcasts,
                                   RecordedBroadcastService recordedBroadcasts, BlockService blocks) {
        this.liveBroadcasts = liveBroadcasts;
        this.recordedBroadcasts = recordedBroadcasts;
        this.blocks = blocks;
    }

    @GetMapping("/")
    public String home() {
        return "redirect:/broadcasts";
    }

    @GetMapping("/broadcasts")
    public String list(@AuthenticationPrincipal MemberPrincipal me, Model model) {
        // 비로그인이면 빈 집합이라 아무것도 거르지 않는다
        Set<Long> hiddenOwners = blocks.blockedBy(me == null ? null : me.memberId());
        // 웹 목록은 방송 중인 라이브만 보여 준다(#136). 끝난 라이브까지 넣는 목록 API와 달리 onAirList()를 쓴다
        model.addAttribute("onAirLives", liveBroadcasts.onAirList().stream()
                .filter(live -> !isBy(live.getOwner(), hiddenOwners)).toList());
        model.addAttribute("broadcasts", recordedBroadcasts.list().stream()
                .filter(recorded -> !isBy(recorded.getOwner(), hiddenOwners)).toList());
        return "broadcasts/list";
    }

    /** 이 소유자의 방송을 가려야 하는가. 소유자 없는 방송(회원 기능 이전 데이터)은 차단할 회원이 없으니 늘 보인다. */
    private static boolean isBy(Member owner, Set<Long> hiddenOwners) {
        return owner != null && hiddenOwners.contains(owner.getId());
    }
}
