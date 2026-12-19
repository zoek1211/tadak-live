package kr.devcourse.chzzk;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.nio.file.Path;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.context.WebApplicationContext;

/**
 * 내 라이브 기록 화면(GET /account/lives, #144). 웹 방송 목록이 끝난 라이브를 숨기므로(#136),
 * 방송자가 자기 끝난 라이브의 시청 화면(삭제 버튼이 있는 곳)으로 가는 길을 여기서 준다.
 * 테스트끼리 한 DB를 쓰므로 회원마다 고유 제목을 써서 자기 것만 확인한다.
 */
@SpringBootTest
class LiveHistoryWebTest {

    @TempDir
    static Path dataDir;

    @DynamicPropertySource
    static void dataDir(DynamicPropertyRegistry registry) {
        registry.add("chzzk.data-dir", dataDir::toString);
    }

    @Autowired
    WebApplicationContext context;

    MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = TestWeb.mvc(context);
    }

    /** 라이브를 시작하고 번호를 돌려준다. */
    String start(MockHttpSession owner, String title) throws Exception {
        String body = mvc.perform(post("/live").session(owner).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"" + title + "\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return String.valueOf((Integer) JsonPath.read(body, "$.id"));
    }

    void end(MockHttpSession owner, String id) throws Exception {
        mvc.perform(post("/live/" + id + "/end").session(owner)).andExpect(status().isOk());
    }

    String history(MockHttpSession session) throws Exception {
        return mvc.perform(get("/account/lives").session(session))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    @Test
    void 내가_한_끝난_라이브만_최신순으로_시청_화면_링크와_함께_보인다() throws Exception {
        MockHttpSession me = TestLogin.member(mvc);
        MockHttpSession other = TestLogin.member(mvc);
        // 회원당 방송 중인 라이브는 하나라서, 끝내고 나서 다음 라이브를 시작한다
        String older = start(me, "기록-내-먼저");
        end(me, older);
        String newer = start(me, "기록-내-나중");
        end(me, newer);
        start(me, "기록-내-방송중");
        String others = start(other, "기록-남의-라이브");
        end(other, others);

        String html = history(me);

        assertThat(html.indexOf("기록-내-나중")).isPositive().isLessThan(html.indexOf("기록-내-먼저"));
        assertThat(html).contains("href=\"/live/" + newer + "\"", "href=\"/live/" + older + "\"");
        // 방송 중인 것은 웹 목록 맨 위에 이미 보이고, 남의 기록은 내 화면에 없다
        assertThat(html).doesNotContain("기록-내-방송중", "기록-남의-라이브");
    }

    @Test
    void 끝난_라이브를_기록에서_찾아_지울_수_있고_지우면_기록으로_돌아온다() throws Exception {
        MockHttpSession me = TestLogin.member(mvc);
        String id = start(me, "기록-지울-라이브");
        end(me, id);

        // 이 기능의 목적: 기록의 링크로 들어간 시청 화면에 삭제 폼이 있어야 한다(watch.html 의 조건이 바뀌면 여기서 잡힌다)
        assertThat(history(me)).contains("href=\"/live/" + id + "\"");
        String watch = mvc.perform(get("/live/" + id).session(me)).andReturn().getResponse().getContentAsString();
        assertThat(watch).contains("action=\"/live/" + id + "/delete\"");

        // 웹 목록이 끝난 라이브를 숨겨서 삭제는 내 라이브 기록에서 들어와 하므로, 그 화면으로 돌려보낸다
        mvc.perform(post("/live/" + id + "/delete").session(me))
                .andExpect(status().isFound())
                .andExpect(redirectedUrl("/account/lives?deleted"));

        String html = mvc.perform(get("/account/lives?deleted").session(me))
                .andReturn().getResponse().getContentAsString();
        assertThat(html).contains("라이브를 지웠습니다").doesNotContain("기록-지울-라이브");
        assertThat(history(me)).doesNotContain("라이브를 지웠습니다");
    }

    @Test
    void 끝난_라이브가_없으면_안내_문구가_보인다() throws Exception {
        MockHttpSession me = TestLogin.member(mvc);

        assertThat(history(me)).contains("끝난 라이브가 없습니다");
    }

    @Test
    void 비로그인은_로그인_화면으로_간다() throws Exception {
        mvc.perform(get("/account/lives"))
                .andExpect(status().isFound())
                .andExpect(redirectedUrl("/login"));
    }

    @Test
    void 내_정보_화면에서_내_라이브_기록으로_가는_링크가_있다() throws Exception {
        MockHttpSession me = TestLogin.member(mvc);

        String account = mvc.perform(get("/account").session(me))
                .andReturn().getResponse().getContentAsString();

        assertThat(account).contains("href=\"/account/lives\"");
    }
}
