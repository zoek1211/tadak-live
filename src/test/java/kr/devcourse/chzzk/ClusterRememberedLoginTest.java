package kr.devcourse.chzzk;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * 클러스터 모드의 로그인 유지(ADR 0006): 토큰 표가 Postgres 에 만들어지고, A 가 준 쿠키가 B 에서도 통하며,
 * 되살린 로그인이 Redis 세션에 저장된다. Docker 가 없으면 건너뛴다.
 */
@Testcontainers(disabledWithoutDocker = true)
class ClusterRememberedLoginTest {

    @TempDir
    Path dataDir;

    @Test
    void A가_준_로그인_유지_쿠키로_B에서_로그인되고_B에서_로그아웃하면_A에서도_끝난다() throws Exception {
        try (var cluster = ClusterHarness.newCluster(dataDir)) {
            var a = cluster.start("A");
            var b = cluster.start("B");
            String loginId = TestLogin.newLoginId();
            form(a.anonymous(), "/signup", "loginId=" + loginId + "&password=password1&nickname=tester&agreeTerms=true");
            HttpResponse<String> login = form(a.anonymous(), "/login",
                    "username=" + loginId + "&password=password1&remember-me=true");
            TestLogin.Http remembered = new TestLogin.Http(a.anonymous().port(), cookie(login, "remember-me"));

            HttpResponse<String> onB = b.withSession(remembered).get("/account");
            assertThat(onB.statusCode()).isEqualTo(200);
            // B 가 되살리며 만든 세션은 Redis 에 있어 A 에서도 세션 쿠키만으로 통한다
            TestLogin.Http restored = new TestLogin.Http(b.anonymous().port(), cookie(onB, "JSESSIONID"));
            assertThat(a.withSession(restored).get("/account").statusCode()).isEqualTo(200);

            b.withSession(remembered).post("/logout");
            assertThat(remembered.get("/account").statusCode()).isEqualTo(302);
            // Redis 에 남아 있던 되살린 세션도 토큰이 없어졌으므로 어느 인스턴스에서든 끝난다
            assertThat(a.withSession(restored).get("/account").statusCode()).isEqualTo(302);
        }
    }

    private static HttpResponse<String> form(TestLogin.Http http, String path, String body) throws Exception {
        return http.send(http.request(path).header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(body)));
    }

    /** 응답이 준 쿠키를 `이름=값` 꼴로. */
    private static String cookie(HttpResponse<String> response, String name) {
        String setCookie = response.headers().allValues("Set-Cookie").stream()
                .filter(c -> c.startsWith(name + "=")).findFirst().orElseThrow();
        return setCookie.substring(0, setCookie.indexOf(';'));
    }
}
