package kr.devcourse.chzzk.live;

import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;
import tools.jackson.databind.ObjectMapper;

/**
 * 브라우저에 내려줄 ICE 서버 목록. 화면에는 자격 증명이 없는 STUN 만 싣고, TURN 은 라이브별 요청에만 답한다:
 * 화면을 연 시점의 자격 증명은 긴 방송에서 늦게 온 시청자를 연결할 때 이미 만료돼 있을 수 있다.
 */
@ControllerAdvice(assignableTypes = LiveBroadcastController.class)
class IceServers {

    /**
     * 연결 하나에 쓸 목록.
     *
     * @param refreshAfterSeconds 이만큼 지나면 목록을 다시 받아 ICE 를 다시 시작한다. TURN 이 없으면 null
     */
    record Answer(List<Object> iceServers, Long refreshAfterSeconds) {
    }

    private final Map<String, String> stun;
    private final String stunJson;
    private final TurnSettings settings;
    private final TurnCredentials turn;

    IceServers(ObjectMapper mapper, @Value("${chzzk.ice.stun-url}") String stunUrl,
               TurnSettings settings, TurnCredentials turn) {
        this.stun = Map.of("urls", stunUrl);
        this.stunJson = mapper.writeValueAsString(List.of(stun));
        this.settings = settings;
        this.turn = turn;
    }

    /** 화면이 싣는 기본 목록(STUN). TURN 이 꺼져 있거나 받지 못했을 때 쓴다. */
    @ModelAttribute("iceServersJson")
    String json() {
        return stunJson;
    }

    /** 중계가 켜졌는지. 꺼져 있으면 화면이 목록을 따로 묻지 않는다. */
    @ModelAttribute("turnRelayEnabled")
    boolean turnRelayEnabled() {
        return settings.enabled();
    }

    /** 이 라이브의 연결에 쓸 목록. TURN 을 받지 못하면 STUN 만 준다. 직접 연결이 먼저라 STUN 을 앞에 둔다. */
    Answer forLive(Long liveId) {
        return turn.forLive(liveId)
                .map(grant -> new Answer(List.of(stun, grant.server()), grant.refreshAfter().toSeconds()))
                .orElseGet(() -> new Answer(List.of(stun), null));
    }

    /** 끝난 라이브의 TURN 자격 증명을 더 쓰지 못하게 한다. */
    void liveEnded(Long liveId) {
        turn.revoke(liveId);
    }
}
