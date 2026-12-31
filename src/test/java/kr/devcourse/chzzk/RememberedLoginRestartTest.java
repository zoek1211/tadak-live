package kr.devcourse.chzzk;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.http.Cookie;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.context.WebApplicationContext;

/** 로그인 유지 토큰은 DB 에 있으므로, 메모리 세션이 사라지는 서버 재시작 뒤에도 로그인이 이어진다(ADR 0006). */
class RememberedLoginRestartTest {

    @TempDir
    Path dataDir;

    @Test
    void 서버를_재시작해도_로그인_유지_쿠키로_로그인된다() throws Exception {
        Cookie cookie;
        try (ConfigurableApplicationContext first = start()) {
            MockMvc mvc = TestWeb.mvc((WebApplicationContext) first);
            mvc.perform(post("/signup").param("loginId", "restart1").param("password", "password1")
                    .param("nickname", "다시온이").param("agreeTerms", "true"));
            cookie = mvc.perform(post("/login").param("username", "restart1").param("password", "password1")
                    .param("remember-me", "true")).andReturn().getResponse().getCookie("remember-me");
        }

        try (ConfigurableApplicationContext second = start()) {
            TestWeb.mvc((WebApplicationContext) second).perform(get("/account").cookie(cookie))
                    .andExpect(status().isOk());
        }
    }

    private ConfigurableApplicationContext start() {
        return new SpringApplicationBuilder(ChzzkApplication.class)
                .run("--chzzk.data-dir=" + dataDir, "--server.port=0");
    }
}
