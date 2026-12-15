package kr.devcourse.chzzk;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * 클러스터 모드의 다른 세션 끊기(SPEC-account-deletion.md 가정 4). 세션은 Redis 에, 회원은 Postgres 에 있다.
 * 인스턴스 A 에서 탈퇴하면, 같은 회원이 B 에서 로그인해 둔 세션도 B 의 다음 요청에서 끊긴다(필터가 요청마다 DB 의 탈퇴 여부를 본다).
 * Docker 가 없으면 건너뛴다.
 */
@Testcontainers(disabledWithoutDocker = true)
class ClusterAccountDeletionTest {

    private static final String DELETION_ON = "--chzzk.account.deletion-enabled=true";

    @TempDir
    Path dataDir;

    @Test
    void A에서_탈퇴하면_B의_같은_회원_세션이_끊긴다() throws Exception {
        try (var cluster = ClusterHarness.newCluster(dataDir)) {
            var a = cluster.start("A", DELETION_ON);
            var b = cluster.start("B", DELETION_ON);
            String loginId = TestLogin.newLoginId();
            TestLogin.Http onA = signUp(a.anonymous(), loginId);
            TestLogin.Http onB = logIn(b.anonymous(), loginId);
            assertThat(onB.get("/account").statusCode()).isEqualTo(200);

            HttpResponse<String> deleted = form(onA, "/account/delete", "password=password1");
            assertThat(deleted.statusCode()).isEqualTo(302);
            assertThat(deleted.headers().firstValue("Location")).hasValueSatisfying(l -> assertThat(l).endsWith("/broadcasts?deleted"));

            HttpResponse<String> next = onB.get("/broadcasts");
            assertThat(next.statusCode()).isEqualTo(302);
            assertThat(next.headers().firstValue("Location")).hasValueSatisfying(l -> assertThat(l).endsWith("/login"));
            // 세션이 끝났으므로 같은 쿠키로는 로그인 전용 화면이 다시 로그인 화면으로 간다
            assertThat(onB.get("/account").statusCode()).isEqualTo(302);
        }
    }

    private static HttpResponse<String> form(TestLogin.Http http, String path, String body) throws Exception {
        return http.send(http.request(path).header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(body)));
    }

    /** 정해진 아이디로 가입하고(바로 로그인) 그 세션 쿠키를 가진 클라이언트. */
    private static TestLogin.Http signUp(TestLogin.Http anonymous, String loginId) throws Exception {
        HttpResponse<String> response = form(anonymous, "/signup",
                "loginId=" + loginId + "&password=password1&nickname=tester&agreeTerms=true");
        return withSessionFrom(anonymous, response);
    }

    /** 같은 회원으로 다른 인스턴스에서 따로 로그인한 세션(다른 기기). */
    private static TestLogin.Http logIn(TestLogin.Http anonymous, String loginId) throws Exception {
        HttpResponse<String> response = form(anonymous, "/login", "username=" + loginId + "&password=password1");
        return withSessionFrom(anonymous, response);
    }

    private static TestLogin.Http withSessionFrom(TestLogin.Http anonymous, HttpResponse<String> response) {
        String setCookie = response.headers().allValues("Set-Cookie").stream()
                .filter(c -> c.startsWith("JSESSIONID=") || c.startsWith("SESSION=")).findFirst().orElseThrow();
        return new TestLogin.Http(anonymous.port(), setCookie.substring(0, setCookie.indexOf(';')));
    }
}
