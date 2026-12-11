package kr.devcourse.chzzk;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.context.WebApplicationContext;

/**
 * 모든 화면 바닥글의 "개인정보처리방침 · 지원" 링크와 회원가입 화면의 처리방침 안내(SPEC-legal-pages.md 가정 7).
 * 스토어 심사자가 어느 화면에서든 처리방침으로 갈 수 있어야 한다.
 */
@SpringBootTest
class LegalLinksWebTest {

    @TempDir
    static Path dataDir;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("chzzk.data-dir", dataDir::toString);
    }

    @Autowired
    WebApplicationContext context;

    /** 비로그인으로 열어 200인지 확인하고 HTML을 돌려준다. */
    String page(String path) throws Exception {
        MvcResult result = TestWeb.mvc(context).perform(get(path)).andReturn();
        assertThat(result.getResponse().getStatus()).as(path).isEqualTo(200);
        return result.getResponse().getContentAsString();
    }

    @Test
    void 여러_화면의_바닥글에_처리방침과_지원_링크가_있다() throws Exception {
        for (String path : List.of("/broadcasts", "/download", "/login", "/signup", "/privacy", "/support")) {
            String html = page(path);
            assertThat(html).as(path).contains("class=\"site-footer\"");
            // 바닥글 안에 두 링크가 있어야 하므로 footer 부분만 잘라 본다.
            String footer = html.substring(html.indexOf("class=\"site-footer\""));
            assertThat(footer).as(path).contains("href=\"/privacy\"", "href=\"/support\"");
        }
    }

    @Test
    void 회원가입_화면에_가입_버튼_위_처리방침_안내가_있다() throws Exception {
        String html = page("/signup");
        // 문장 속 "개인정보처리방침"이 곧 링크다.
        int notice = html.indexOf("가입하면 <a href=\"/privacy\">개인정보처리방침</a>에 따라 정보를 처리합니다");
        int button = html.indexOf("<button type=\"submit\" class=\"button\">가입</button>");
        assertThat(notice).isPositive();
        assertThat(notice).as("안내 문장은 가입 버튼 위").isLessThan(button);
        // 필요한 최소 정보만 받으므로 별도 동의 체크박스는 두지 않는다(스펙 가정 7).
        assertThat(html).doesNotContain("type=\"checkbox\"");
    }

    /**
     * 머리글을 쓰는 화면은 바닥글도 써야 한다. 새 화면을 만들면서 바닥글을 빠뜨리면 여기서 잡힌다
     * (모든 화면을 MockMvc 로 열려면 로그인·방송 데이터가 필요해, 템플릿 파일을 직접 검사한다).
     */
    @Test
    void 머리글을_쓰는_모든_템플릿이_바닥글도_쓴다() throws IOException {
        Path templates = Path.of("src/main/resources/templates");
        try (Stream<Path> files = Files.walk(templates)) {
            List<Path> pages = files.filter(p -> p.toString().endsWith(".html")).toList();
            for (Path p : pages) {
                String html = Files.readString(p);
                if (html.contains("fragments/layout :: header")) {
                    assertThat(html).as(p.toString()).contains("fragments/layout :: footer");
                }
            }
        }
    }
}
