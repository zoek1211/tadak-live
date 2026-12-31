package kr.devcourse.chzzk;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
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

    @Autowired
    JdbcTemplate jdbc;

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
        return history(session, "");
    }

    /** 물음표부터 시작하는 쿼리(예: "?page=2")를 붙여 기록 화면을 연다. 어떤 값이든 200 이어야 한다. */
    String history(MockHttpSession session, String query) throws Exception {
        return mvc.perform(get("/account/lives" + query).session(session))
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
        assertThat(html).contains("라이브를 지웠어요").doesNotContain("기록-지울-라이브");
        assertThat(history(me)).doesNotContain("라이브를 지웠어요");
    }

    /** 끝난 라이브를 count 개 만들고 만든 순서대로 번호를 돌려준다. 제목은 "이름표-01-끝"부터(뒤의 "-끝"은 부분 일치를 막는다). */
    List<String> endedLives(MockHttpSession owner, String label, int count) throws Exception {
        List<String> ids = new ArrayList<>();
        for (int i = 1; i <= count; i++) {
            String id = start(owner, "%s-%02d-끝".formatted(label, i));
            end(owner, id);
            ids.add(id);
        }
        return ids;
    }

    /** 화면에 나온 시청 화면 링크의 라이브 번호를 나온 순서대로. */
    static List<String> liveIds(String html) {
        return Pattern.compile("href=\"/live/(\\d+)[\"?]").matcher(html).results().map(m -> m.group(1)).toList();
    }

    @Test
    void 한_쪽에_최신_20개씩_보이고_나머지는_다음_링크로_이어진다() throws Exception {
        MockHttpSession me = TestLogin.member(mvc);
        List<String> newestFirst = endedLives(me, "쪽나눔", 21).reversed();

        String first = history(me);
        assertThat(liveIds(first)).isEqualTo(newestFirst.subList(0, 20));
        assertThat(first).contains("href=\"/account/lives?page=2\"").doesNotContain("rel=\"prev\"");

        String second = history(me, "?page=2");
        assertThat(liveIds(second)).isEqualTo(newestFirst.subList(20, 21));
        assertThat(second).contains("href=\"/account/lives?page=1\"").doesNotContain("rel=\"next\"");
    }

    @Test
    void 시작_시각이_모두_같아도_쪽을_이으면_번호_내림차순이고_겹치거나_빠지지_않는다() throws Exception {
        MockHttpSession me = TestLogin.member(mvc);
        List<String> ids = endedLives(me, "같은시각", 21);
        // 앱으로는 같은 시각을 만들 수 없어 DB 에서 맞춘다. 남의 라이브는 건드리지 않게 이 테스트의 제목만 고른다
        int updated = jdbc.update("update live_broadcast set started_at = timestamp with time zone '2026-01-01 00:00:00+00' "
                + "where title like '같은시각-%'");
        assertThat(updated).isEqualTo(21);

        List<String> bothPages = new ArrayList<>(liveIds(history(me)));
        bothPages.addAll(liveIds(history(me, "?page=2")));

        assertThat(bothPages).isEqualTo(ids.reversed());
    }

    @Test
    void 딱_한_쪽이면_이동_링크가_없다() throws Exception {
        MockHttpSession me = TestLogin.member(mvc);
        endedLives(me, "딱한쪽", 20);

        assertThat(history(me)).doesNotContain("rel=\"next\"", "rel=\"prev\"");
    }

    @Test
    void 숫자가_아니거나_1보다_작은_쪽은_첫_쪽을_보여_준다() throws Exception {
        MockHttpSession me = TestLogin.member(mvc);
        endedLives(me, "이상한쪽", 21);

        for (String query : List.of("?page=0", "?page=-1", "?page=abc", "?page=", "?page=1.5", "?page=99999999999")) {
            assertThat(history(me, query)).as(query).contains("이상한쪽-21-끝").doesNotContain("이상한쪽-01-끝");
        }
    }

    @Test
    void 내용이_있는_쪽보다_뒤를_열면_마지막_쪽을_보여_준다() throws Exception {
        MockHttpSession me = TestLogin.member(mvc);
        endedLives(me, "뒤쪽", 21);

        // int 최댓값은 시작 위치(쪽 x 20)가 int 를 넘겨도 500 이 나지 않는지 본다
        for (String query : List.of("?page=3", "?page=" + Integer.MAX_VALUE)) {
            assertThat(history(me, query)).as(query).contains("뒤쪽-01-끝", "href=\"/account/lives?page=1\"")
                    .doesNotContain("뒤쪽-21-끝");
        }
        assertThat(history(TestLogin.member(mvc), "?page=3")).contains("끝난 라이브가 없어요");
    }

    @Test
    void 지우면_보던_쪽으로_돌아오고_그_쪽이_비면_마지막_쪽이_보인다() throws Exception {
        MockHttpSession me = TestLogin.member(mvc);
        List<String> ids = endedLives(me, "지운뒤", 22);

        // 둘째 쪽에 01, 02 가 있다. 02 를 지우면 둘째 쪽에 01 이 남는다
        assertThat(deleteFromSecondPage(me, ids.get(1)))
                .contains("라이브를 지웠어요", "지운뒤-01-끝").doesNotContain("지운뒤-22-끝");
        // 01 까지 지우면 둘째 쪽이 비어 첫 쪽이 마지막 쪽이 된다
        assertThat(deleteFromSecondPage(me, ids.get(0)))
                .contains("라이브를 지웠어요", "지운뒤-22-끝").doesNotContain("끝난 라이브가 없어요");
    }

    /** 둘째 쪽의 링크로 시청 화면에 들어가 그 화면의 폼이 보내는 값으로 지우고, 돌아온 기록 화면을 준다. */
    String deleteFromSecondPage(MockHttpSession me, String id) throws Exception {
        assertThat(history(me, "?page=2")).contains("href=\"/live/" + id + "?historyPage=2\"");
        String watch = mvc.perform(get("/live/" + id + "?historyPage=2").session(me))
                .andReturn().getResponse().getContentAsString();
        assertThat(watch).contains("name=\"historyPage\" value=\"2\"");
        mvc.perform(post("/live/" + id + "/delete").param("historyPage", "2").session(me))
                .andExpect(status().isFound())
                .andExpect(redirectedUrl("/account/lives?deleted&page=2"));
        return history(me, "?deleted&page=2");
    }

    @Test
    void 돌아갈_쪽_값이_이상해도_지우고_첫_쪽으로_돌아온다() throws Exception {
        MockHttpSession me = TestLogin.member(mvc);
        String id = endedLives(me, "이상한-돌아갈-쪽", 1).getFirst();

        // 받은 글을 그대로 주소에 붙이지 않고 숫자로 읽은 값만 쓴다
        mvc.perform(post("/live/" + id + "/delete").param("historyPage", "2&x=//evil.example").session(me))
                .andExpect(status().isFound())
                .andExpect(redirectedUrl("/account/lives?deleted"));
    }

    @Test
    void 끝난_라이브가_없으면_안내_문구가_보인다() throws Exception {
        MockHttpSession me = TestLogin.member(mvc);

        assertThat(history(me)).contains("끝난 라이브가 없어요");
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
