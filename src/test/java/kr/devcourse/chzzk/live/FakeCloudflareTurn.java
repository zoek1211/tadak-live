package kr.devcourse.chzzk.live;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Cloudflare Realtime TURN 자격 증명 API 를 흉내 내는 로컬 HTTP 서버. 응답 모양은 공식 문서의 예를 따른다
 * (developers.cloudflare.com/realtime/turn/generate-credentials/). 발급할 때마다 user-1, user-2 … 를 준다.
 */
public class FakeCloudflareTurn implements AutoCloseable {

    /** 테스트가 쓰는 가짜 키 ID 와 토큰. */
    public static final String KEY_ID = "test-key-id";
    public static final String TOKEN = "k1-test-token";

    /** 받은 요청 한 건. */
    public record Received(String method, String path, String authorization, String contentLength, String body) {
    }

    private final HttpServer server;
    private final List<Received> requests = new CopyOnWriteArrayList<>();
    private final AtomicInteger issued = new AtomicInteger();
    private volatile int failStatus;
    private final AtomicInteger revokeFailures = new AtomicInteger();
    private volatile Duration delay = Duration.ZERO;

    /** 빈 포트에서 바로 받기 시작한다. */
    public FakeCloudflareTurn() {
        try {
            server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        server.createContext("/", this::answer);
        // 느린 응답 하나가 다른 요청을 막지 않게 요청마다 스레드를 쓴다
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        server.start();
    }

    /** chzzk.turn.base-url 에 넣을 주소. */
    public String baseUrl() {
        return "http://localhost:" + server.getAddress().getPort();
    }

    /** 이 뒤의 요청에 이 상태 코드로 실패한다(0 이면 정상). */
    public void failWith(int status) {
        failStatus = status;
    }

    /** 이 뒤의 무효화 요청을 이 횟수만큼 500 으로 실패시킨다. */
    public void failRevocations(int times) {
        revokeFailures.set(times);
    }

    /** 이 뒤의 응답을 이만큼 늦춘다. */
    public void delay(Duration duration) {
        delay = duration;
    }

    /** 발급 요청들. */
    public List<Received> generations() {
        return requests.stream().filter(r -> r.path().endsWith("/credentials/generate-ice-servers")).toList();
    }

    /** 무효화를 요청받은 사용자 이름들(실패로 답한 요청도 센다). */
    public List<String> revoked() {
        return requests.stream().map(Received::path).filter(p -> p.endsWith("/revoke"))
                .map(p -> p.replaceAll(".*/credentials/(.*)/revoke", "$1")).toList();
    }

    private void answer(HttpExchange exchange) throws IOException {
        try (exchange) {
            String path = exchange.getRequestURI().getPath();
            requests.add(new Received(exchange.getRequestMethod(), path,
                    exchange.getRequestHeaders().getFirst("Authorization"),
                    exchange.getRequestHeaders().getFirst("Content-Length"),
                    new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8)));
            Thread.sleep(delay);
            if (failStatus != 0) {
                exchange.sendResponseHeaders(failStatus, -1);
            } else if (path.endsWith("/revoke")) {
                if (revokeFailures.getAndUpdate(left -> Math.max(0, left - 1)) > 0) {
                    exchange.sendResponseHeaders(500, -1);
                    return;
                }
                exchange.sendResponseHeaders(204, -1);
            } else {
                byte[] body = iceServers("user-" + issued.incrementAndGet()).getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(201, body.length);
                exchange.getResponseBody().write(body);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static String iceServers(String username) {
        return """
                {"iceServers":[
                  {"urls":["stun:stun.cloudflare.com:3478","stun:stun.cloudflare.com:443"]},
                  {"urls":["turn:turn.cloudflare.com:3478?transport=udp","turn:turn.cloudflare.com:53?transport=udp",
                           "turn:turn.cloudflare.com:3478?transport=tcp","turns:turn.cloudflare.com:5349?transport=tcp",
                           "turn:turn.cloudflare.com:443?transport=udp","turn:turn.cloudflare.com:80?transport=tcp",
                           "turns:turn.cloudflare.com:443?transport=tcp"],
                   "username":"%s","credential":"pass-of-%s"}]}
                """.formatted(username, username);
    }

    @Override
    public void close() {
        server.stop(0);
    }
}
