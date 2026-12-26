package kr.devcourse.chzzk;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doReturn;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.nio.file.Path;
import kr.devcourse.chzzk.live.LiveAudience;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.context.WebApplicationContext;

@SpringBootTest
class LiveBroadcastWebTest {

    @TempDir
    static Path dataDir;

    @DynamicPropertySource
    static void dataDir(DynamicPropertyRegistry registry) {
        registry.add("chzzk.data-dir", dataDir::toString);
    }

    @Autowired
    WebApplicationContext context;

    /** 실제로 시청자 소켓을 여러 개 붙이지 않고 시청 인원만 정하려고 감싼다. 정하지 않은 테스트에서는 원래대로 센다. */
    @MockitoSpyBean
    LiveAudience liveAudience;

    MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = TestWeb.mvc(context);
    }

    @Test
    void 제목을_보내_라이브를_시작하면_라이브_방송_id를_돌려준다() throws Exception {
        mvc.perform(startLive("첫 라이브").session(TestLogin.member(mvc)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").isNumber());
    }

    @Test
    void 공백만_있는_제목으로는_라이브를_시작할_수_없다() throws Exception {
        mvc.perform(startLive("   ").session(TestLogin.member(mvc)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void 잘못된_제목은_400과_사용자에게_보여줄_메시지를_돌려준다() throws Exception {
        mvc.perform(startLive("   ").session(TestLogin.member(mvc)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("제목을 입력해 주세요."));
        mvc.perform(startLive("가".repeat(201)).session(TestLogin.member(mvc)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("제목은 200자 이하로 입력해 주세요."));
    }

    @Test
    void 방송_목록은_라이브_방송_섹션과_녹화방송_섹션을_함께_보여주고_라이브에는_방송_중_배지가_붙는다() throws Exception {
        String recordedUrl = mvc.perform(multipart("/broadcasts").session(MemberSessions.signUpAs(mvc, "등록자"))
                        .param("title", "목록의 녹화방송")
                        .param("videoUrl", "https://cdn.example.com/vod/rec.mp4"))
                .andReturn().getResponse().getRedirectedUrl();
        String liveId = startedId(mvc.perform(startLive("목록의 라이브").session(TestLogin.member(mvc))).andReturn().getResponse().getContentAsString());

        String html = mvc.perform(get("/broadcasts"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(html).contains("지금 타는 중", "다시 보기", "목록의 라이브", "목록의 녹화방송",
                "href=\"/live/" + liveId + "\"", "href=\"" + recordedUrl + "\"", "타는 중", "불가에 0명",
                // 라이브가 있으면 장면을 한 화면에 담고(home--live), 불 크기는 앉은 사람 수를 따른다(data-seated)
                "home--live", "data-seated=\"0\"");
        assertThat(html.indexOf("목록의 라이브")).isLessThan(html.indexOf("목록의 녹화방송"));
    }

    /** 앱(desktop/test/list.test.ts)과 같은 규칙인지 본다: 다섯 명까지는 인원 그대로, 그보다 많으면 가장 큰 불. */
    @ParameterizedTest
    @CsvSource({"3, 3", "5, 5", "9, 5"})
    void 홈의_불은_앉은_사람_수만큼_커지고_다섯_명에서_멈춘다(int audience, int seated) throws Exception {
        startedId(mvc.perform(startLive("모이는 라이브").session(TestLogin.member(mvc))).andReturn().getResponse().getContentAsString());
        doReturn(audience).when(liveAudience).count(anyLong());

        String html = mvc.perform(get("/broadcasts"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        // 불 크기는 멈춰도 글자의 인원은 실제 수를 보여준다
        assertThat(html).contains("data-seated=\"" + seated + "\"", "불가에 " + audience + "명");
    }

    @Test
    void 시청_화면은_라이브_방송의_제목과_방송_상태를_보여준다() throws Exception {
        String liveId = startedId(mvc.perform(startLive("시청할 라이브").session(TestLogin.member(mvc))).andReturn().getResponse().getContentAsString());

        mvc.perform(get("/live/" + liveId))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("시청할 라이브")))
                .andExpect(content().string(containsString("타는 중")));
    }

    /** 휴대폰에서는 문서 순서대로 쌓이므로, 이야기가 후원보다 먼저 나와야 영상 바로 아래에 온다. */
    @Test
    void 시청_화면은_이야기를_후원보다_먼저_둔다() throws Exception {
        String liveId = startedId(mvc.perform(startLive("이야기 먼저").session(TestLogin.member(mvc))).andReturn().getResponse().getContentAsString());

        String html = mvc.perform(get("/live/" + liveId)).andReturn().getResponse().getContentAsString();

        assertThat(html).containsSubsequence("id=\"player\"", "id=\"comments\"", "장작 넣기");
    }

    @Test
    void 없는_라이브_방송의_시청_화면은_404다() throws Exception {
        mvc.perform(get("/live/999999")).andExpect(status().isNotFound());
    }

    @Test
    void 송출_화면은_제목_입력과_카메라_마이크_미리보기와_방송_시작_버튼을_갖는다() throws Exception {
        mvc.perform(get("/live/new").session(TestLogin.member(mvc)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("name=\"title\"")))
                .andExpect(content().string(containsString("<video")))
                .andExpect(content().string(containsString("getUserMedia")))
                .andExpect(content().string(containsString("id=\"start-button\">불 피우기")));
    }

    @Test
    void 송출_화면은_카메라_전환_버튼과_화질_제한과_HTTPS_안내를_갖는다() throws Exception {
        mvc.perform(get("/live/new").session(TestLogin.member(mvc)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("id=\"switch-camera-button\"")))
                .andExpect(content().string(containsString("facingMode")))
                .andExpect(content().string(containsString("frameRate: { max: 30 }")))
                .andExpect(content().string(containsString("HTTPS")));
    }

    @Test
    void 시청_화면은_음소거_해제_버튼을_갖는다() throws Exception {
        String liveId = startedId(mvc.perform(startLive("음소거 라이브").session(TestLogin.member(mvc))).andReturn().getResponse().getContentAsString());

        mvc.perform(get("/live/" + liveId))
                .andExpect(content().string(containsString("id=\"unmute-button\"")))
                .andExpect(content().string(containsString("소리 켜기")));
    }

    @Test
    void 송출_화면에서_헤더로_갈_수_있다() throws Exception {
        mvc.perform(get("/broadcasts"))
                .andExpect(content().string(containsString("href=\"/live/new\"")));
    }

    static String startedId(String json) {
        return String.valueOf((Integer) JsonPath.read(json, "$.id"));
    }

    static MockHttpServletRequestBuilder startLive(String title) {
        return post("/live")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"" + title + "\"}");
    }
}
