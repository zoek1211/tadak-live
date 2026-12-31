package kr.devcourse.chzzk.report;

import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/** 머리글의 신고 수를 필요할 때만 세는지(#190). 화면의 숫자만 봐서는 필요 없는 조회가 늘어도 알 수 없어 호출 횟수를 본다. */
@SpringBootTest(properties = "chzzk.moderation.admins=1:countadmin")
class OpenReportCountQueryTest {

    @TempDir
    static Path dataDir;

    @DynamicPropertySource
    static void dataDir(DynamicPropertyRegistry registry) {
        registry.add("chzzk.data-dir", dataDir::toString);
    }

    @Autowired
    WebApplicationContext context;

    @MockitoSpyBean
    ReportService reports;

    @Test
    void 운영자의_정적_파일_요청에서는_세지_않고_화면에서는_한_번만_센다() throws Exception {
        MockMvc mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        MockHttpSession admin = (MockHttpSession) mvc.perform(post("/signup").with(csrf()).param("loginId", "countadmin")
                        .param("password", "password1").param("nickname", "운영자").param("agreeTerms", "true"))
                .andExpect(status().is3xxRedirection()).andReturn().getRequest().getSession(false);
        clearInvocations(reports);

        mvc.perform(get("/css/app.css").session(admin)).andExpect(status().isOk());
        verify(reports, never()).openCount();

        // 템플릿은 값을 여러 번 읽는다
        mvc.perform(get("/broadcasts").session(admin)).andExpect(status().isOk());
        verify(reports, times(1)).openCount();
    }
}
