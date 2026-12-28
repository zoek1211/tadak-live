package kr.devcourse.chzzk;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.context.WebApplicationContext;

/**
 * 장작에 앉은 타닥이(#164의 ⓒ 자세)가 웹 모닥불마다 몸 → 장작 → 손발 순서로 그려지는지 본다(#168).
 *
 * CSS 에 z-index 가 없어 HTML 순서가 곧 겹치는 순서다. 손발(camp :: sitLimbs)이 장작(camp :: logs)보다 앞서면
 * 손발이 장작 뒤로 숨어 타닥이가 다시 서 있는 것처럼 보인다. 웹은 홈 두 곳(타는 중, 불 없음)과 앱 받기 한 곳에서
 * 손으로 배치하므로 한 곳만 어긋나기 쉽다. 데스크톱은 desktop/test/list.test.ts 가 같은 순서를 지킨다.
 *
 * 상태마다 데이터 폴더를 따로 써서 Spring 문맥을 나눈다: 같은 문맥이면 다른 테스트가 켠 라이브가 "불 없음" 홈을 바꾼다.
 */
class CampfireSittingWebTest {

    @TempDir
    static Path dataDir;

    /** 모닥불 상자의 시작. 다음 모닥불 시작(또는 문서 끝)까지를 한 모닥불의 내용으로 본다 */
    private static final String FIRE_START = "class=\"campfire__fire\"";

    /**
     * html 안의 모닥불이 expectedFires 개이고, 모두 몸 → 장작 → 손발 순서인지 확인한다.
     * 각 모닥불 안에서 처음 나오는 위치만 보므로, 그 뒤에 이어지는 페이지 내용은 결과에 영향을 주지 않는다.
     */
    static void assertSittingOrder(String html, int expectedFires) {
        List<String> fires = firesIn(html);
        assertThat(fires).as("모닥불(.campfire__fire) 개수").hasSize(expectedFires);
        for (int i = 0; i < fires.size(); i++) {
            String fire = fires.get(i);
            int body = indexOfClass(fire, "campfire__mascot");
            int logs = indexOfClass(fire, "camp-logs");
            int limbs = indexOfClass(fire, "campfire__limbs");
            // 못 찾으면 -1 이라 순서 비교가 우연히 통과할 수 있어, 셋 다 있는지 먼저 본다
            assertThat(List.of(body, logs, limbs)).as("%d번째 모닥불의 몸·장작·손발 위치", i + 1).allMatch(at -> at >= 0);
            assertThat(body).as("%d번째 모닥불: 몸이 장작보다 먼저(뒤에) 그려진다", i + 1).isLessThan(logs);
            assertThat(logs).as("%d번째 모닥불: 손발이 장작보다 나중에(앞에) 그려진다", i + 1).isLessThan(limbs);
        }
    }

    /** html 을 모닥불 시작 위치마다 잘라, 각 모닥불부터 다음 모닥불 직전까지의 글자를 돌려준다 */
    private static List<String> firesIn(String html) {
        List<String> fires = new ArrayList<>();
        int at = html.indexOf(FIRE_START);
        while (at >= 0) {
            int next = html.indexOf(FIRE_START, at + FIRE_START.length());
            fires.add(html.substring(at, next < 0 ? html.length() : next));
            at = next;
        }
        return fires;
    }

    /** class 속성에 name 이 낱말로 들어 있는 첫 태그의 위치. 없으면 -1 */
    private static int indexOfClass(String fragment, String name) {
        Matcher m = Pattern.compile("class=\"[^\"]*\\b" + Pattern.quote(name) + "\\b[^\"]*\"").matcher(fragment);
        return m.find() ? m.start() : -1;
    }

    /** 페이지를 열어 200 인지 보고 HTML 을 돌려준다 */
    static String html(MockMvc mvc, String path) throws Exception {
        return mvc.perform(get(path)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    @Nested
    @SpringBootTest
    class 타는_불이_없을_때 {

        @DynamicPropertySource
        static void properties(DynamicPropertyRegistry registry) {
            registry.add("chzzk.data-dir", () -> dataDir.resolve("quiet").toString());
        }

        @Autowired
        WebApplicationContext context;

        @Test
        void 홈의_졸린_타닥이가_장작에_걸터앉는다() throws Exception {
            String home = html(TestWeb.mvc(context), "/broadcasts");
            // 불 없음 상태인지 먼저 확인한다(타는 중 모닥불이 섞이면 아래 확인이 다른 곳을 본다)
            assertThat(home).contains("campfire__ground--quiet");
            assertSittingOrder(home, 1);
        }

        @Test
        void 앱_받기의_타닥이가_장작에_걸터앉는다() throws Exception {
            assertSittingOrder(html(TestWeb.mvc(context), "/download"), 1);
        }
    }

    @Nested
    @SpringBootTest
    class 라이브가_타는_중일_때 {

        @DynamicPropertySource
        static void properties(DynamicPropertyRegistry registry) {
            registry.add("chzzk.data-dir", () -> dataDir.resolve("live").toString());
        }

        @Autowired
        WebApplicationContext context;

        @Test
        void 홈의_타닥이가_장작에_걸터앉는다() throws Exception {
            MockMvc mvc = TestWeb.mvc(context);
            mvc.perform(LiveBroadcastWebTest.startLive("모닥불 순서 라이브").session(TestLogin.member(mvc))).andExpect(status().isOk());

            String home = html(mvc, "/broadcasts");
            assertThat(home).contains("home--live").doesNotContain("campfire__ground--quiet");
            assertSittingOrder(home, 1);
        }
    }
}
