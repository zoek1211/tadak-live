package kr.devcourse.chzzk.live;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Cloudflare Realtime TURN 의 자격 증명 API 호출(발급, 무효화).
 * 주소와 응답 모양은 developers.cloudflare.com/realtime/turn/generate-credentials/ 를 따른다.
 */
@Component
class CloudflareTurnClient {

    /** 브라우저 RTCIceServer 로 그대로 내려가는 TURN 서버 한 벌. */
    record TurnServer(List<String> urls, String username, String credential) {
    }

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final TurnSettings settings;
    private final RestClient client;

    /** 제한 시간을 짧게 둔다: 시청자가 첫 영상을 기다리는 길목이라, 늦으면 STUN 만으로 시작하는 편이 낫다. */
    CloudflareTurnClient(TurnSettings settings,
                         @Value("${chzzk.turn.base-url:https://rtc.live.cloudflare.com}") String baseUrl,
                         @Value("${chzzk.turn.connect-timeout:1s}") Duration connectTimeout,
                         @Value("${chzzk.turn.read-timeout:2s}") Duration readTimeout) {
        this.settings = settings;
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(connectTimeout).build());
        factory.setReadTimeout(readTimeout);
        this.client = RestClient.builder().baseUrl(baseUrl).requestFactory(factory).build();
    }

    /** 새 자격 증명을 받는다. 실패는 모두 RuntimeException 이다. 회원·방송 정보는 보내지 않는다. */
    TurnServer generate() {
        String body = client.post()
                .uri("/v1/turn/keys/{keyId}/credentials/generate-ice-servers", settings.keyId())
                .headers(headers -> headers.setBearerAuth(settings.apiToken()))
                .contentType(MediaType.APPLICATION_JSON)
                // 객체로 넘기면 길이를 모른 채 조각(chunked)으로 나간다. 문자열은 Content-Length 가 붙어 어느 서버든 읽는다
                .body("{\"ttl\":" + settings.ttl().toSeconds() + "}")
                .retrieve().body(String.class);
        // 응답에는 STUN 묶음과 TURN 묶음이 함께 온다. STUN 은 이미 설정한 것을 쓰므로 자격 증명이 있는 묶음만 고른다
        for (JsonNode server : JSON.readTree(body == null ? "{}" : body).path("iceServers")) {
            String username = server.path("username").asString("");
            String credential = server.path("credential").asString("");
            List<String> urls = relayUrls(server.path("urls"));
            if (!username.isEmpty() && !credential.isEmpty() && !urls.isEmpty()) {
                return new TurnServer(urls, username, credential);
            }
        }
        throw new IllegalStateException("응답에 TURN 서버가 없습니다");
    }

    /** 만료 전에 무효로 만든다. 그 뒤로는 중계 요금이 이 자격 증명으로 늘지 않는다. */
    void revoke(String username) {
        client.post().uri("/v1/turn/keys/{keyId}/credentials/{username}/revoke", settings.keyId(), username)
                .headers(headers -> headers.setBearerAuth(settings.apiToken()))
                .retrieve().toBodilessEntity();
    }

    private static List<String> relayUrls(JsonNode urls) {
        List<String> relays = new ArrayList<>();
        for (JsonNode node : urls) {
            String url = node.asString("");
            // 53번 포트는 브라우저가 막아 시간 초과만 기다리게 된다. 지금 문서의 목록에는 없지만 다시 오더라도 뺀다
            if ((url.startsWith("turn:") || url.startsWith("turns:")) && !url.matches("turns?:[^:]+:53(\\?.*)?")) {
                relays.add(url);
            }
        }
        return relays;
    }
}
