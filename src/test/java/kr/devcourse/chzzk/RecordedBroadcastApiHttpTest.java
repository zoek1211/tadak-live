package kr.devcourse.chzzk;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpRequest;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * 앱이 보내는 삭제 요청을 실제 HTTP 로 확인한다(#202). MockMvc 의 csrf() 는 같은 컨텍스트의 CSRF 필터가 쓰는 저장소를
 * 테스트용으로 바꿔 실제 쿠키 저장소의 동작을 볼 수 없으므로, MockMvc 를 쓰는 RecordedBroadcastApiTest 와 나눈다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class RecordedBroadcastApiHttpTest {

    @TempDir
    static Path dataDir;

    @DynamicPropertySource
    static void dataDir(DynamicPropertyRegistry registry) {
        registry.add("chzzk.data-dir", dataDir::toString);
    }

    @LocalServerPort
    int port;

    /**
     * 앱을 껐다 켜면 웹뷰에 XSRF-TOKEN 쿠키가 없어 앱이 값을 만들어 쿠키와 헤더에 똑같이 싣는다(server_call.rs).
     * TestLogin.Http 가 요청을 그렇게 보낸다.
     */
    @Test
    void 앱이_직접_만든_CSRF_쿠키와_헤더가_같으면_지운다() throws Exception {
        TestLogin.Http owner = TestLogin.member(port);
        String page = owner.send(owner.request("/broadcasts")
                        .header("Content-Type", "application/x-www-form-urlencoded")
                        .POST(HttpRequest.BodyPublishers.ofString("title=mine&videoUrl=https://cdn.example.com/vod/x.mp4")))
                .headers().firstValue("Location").orElseThrow();
        String api = "/api" + URI.create(page).getPath();

        assertThat(owner.send(owner.request(api).DELETE()).statusCode()).isEqualTo(204);
        assertThat(owner.send(owner.request(api).DELETE()).statusCode()).isEqualTo(404);
    }
}
