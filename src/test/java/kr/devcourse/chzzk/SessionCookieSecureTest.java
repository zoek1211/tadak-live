package kr.devcourse.chzzk;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * 배포(Caddy 뒤 HTTP)에서는 CHZZK_COOKIE_SECURE=true 로 로그인 세션 쿠키에 Secure 를 붙인다.
 * 로그인 유지 쿠키(ADR 0006)도 같은 설정을 따른다.
 * 로컬 HTTP 실행(기본값)에서는 붙이지 않는다. 그렇지 않으면 브라우저가 http://localhost 에서 쿠키를 버린다.
 */
class SessionCookieSecureTest {

    @TempDir
    static Path dataDir;

    static String signUpSessionCookie(int port) throws Exception {
        return signUpCookie(port, "JSESSIONID");
    }

    /** 앱에서 가입하면(User-Agent 의 앱 표시) 세션 쿠키와 로그인 유지 쿠키를 함께 받는다. 이름으로 골라 돌려준다. */
    static String signUpCookie(int port, String name) throws Exception {
        TestLogin.Http anonymous = TestLogin.Http.anonymous(port);
        HttpResponse<String> response = anonymous.send(anonymous.request("/signup")
                .header("User-Agent", "Mozilla/5.0 TadakLiveApp (ios)")
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(
                        "loginId=" + TestLogin.newLoginId() + "&password=password1&nickname=tester&agreeTerms=true")));
        return response.headers().allValues("Set-Cookie").stream()
                .filter(c -> c.startsWith(name + "=")).findFirst().orElseThrow();
    }

    @Nested
    @SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
    class 배포_설정 {

        @DynamicPropertySource
        static void properties(DynamicPropertyRegistry registry) {
            registry.add("chzzk.data-dir", () -> dataDir.resolve("secure").toString());
            registry.add("CHZZK_COOKIE_SECURE", () -> "true");
        }

        @LocalServerPort
        int port;

        @Test
        void CHZZK_COOKIE_SECURE_가_true_면_로그인_세션_쿠키에_Secure_가_붙는다() throws Exception {
            assertThat(signUpSessionCookie(port)).containsIgnoringCase("; Secure");
        }

        @Test
        void 로그인_유지_쿠키에도_Secure_가_붙는다() throws Exception {
            assertThat(signUpCookie(port, "remember-me")).containsIgnoringCase("; Secure")
                    .containsIgnoringCase("; HttpOnly").containsIgnoringCase("; SameSite=Lax");
        }
    }

    @Nested
    @SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
    class 기본_설정 {

        @DynamicPropertySource
        static void properties(DynamicPropertyRegistry registry) {
            registry.add("chzzk.data-dir", () -> dataDir.resolve("default").toString());
        }

        @LocalServerPort
        int port;

        @Test
        void 기본값이면_로그인_세션_쿠키에_Secure_가_없다() throws Exception {
            assertThat(signUpSessionCookie(port)).doesNotContainIgnoringCase("Secure");
        }

        @Test
        void 기본값이면_로그인_유지_쿠키에_Secure_가_없다() throws Exception {
            assertThat(signUpCookie(port, "remember-me")).doesNotContainIgnoringCase("Secure");
        }
    }
}
