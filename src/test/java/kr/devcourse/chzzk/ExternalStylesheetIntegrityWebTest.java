package kr.devcourse.chzzk;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.context.WebApplicationContext;

/**
 * 모든 화면이 함께 쓰는 머리(fragments/layout.html)의 외부 스타일시트가 해시(SRI)로 묶여 있는지 본다.
 *
 * <p>외부 CSS 도 속성 선택자({@code input[value^="a"] { background: url(...) }})로 입력값이나 CSRF 토큰을 밖으로
 * 보낼 수 있다. 이 머리는 로그인·회원가입·후원 화면에도 붙으므로, 버전을 고정한 CDN 파일은 {@code integrity} 로
 * 내용을 고정해 CDN 이 바뀌어도 브라우저가 받지 않게 한다. 새 외부 스타일시트를 더하면서 해시를 빼먹으면 이 테스트가 잡는다.
 * (Google Fonts CSS 는 브라우저마다 내용이 달라 SRI 를 붙일 수 없어 검사에서 뺀다.)
 */
@SpringBootTest
class ExternalStylesheetIntegrityWebTest {

    @TempDir
    static Path dataDir;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("chzzk.data-dir", () -> dataDir.toString());
    }

    @Autowired
    WebApplicationContext context;

    /** {@code <link ...>} 태그 하나(여러 줄로 나뉘어 있어도 된다). */
    private static final Pattern LINK_TAG = Pattern.compile("<link\\b[^>]*>", Pattern.DOTALL);

    @Test
    void 로그인_화면의_jsDelivr_스타일시트에_integrity와_crossorigin이_있다() throws Exception {
        // 로그인 화면: 비로그인으로 열리고 입력 폼과 CSRF 토큰이 있는, 이 검사가 지키려는 바로 그 화면이다
        String html = TestWeb.mvc(context).perform(get("/login")).andReturn().getResponse().getContentAsString();

        List<String> cdnStylesheets = LINK_TAG.matcher(html).results()
                .map(r -> r.group())
                .filter(tag -> tag.contains("rel=\"stylesheet\"") && tag.contains("https://cdn.jsdelivr.net/"))
                .toList();

        // 하나도 없으면 아래 검사가 아무것도 확인하지 않고 통과하므로, 먼저 찾았는지부터 본다
        assertThat(cdnStylesheets).as("jsDelivr 스타일시트(Pretendard)").isNotEmpty();
        for (String tag : cdnStylesheets) {
            Matcher integrity = Pattern.compile("integrity=\"(sha384|sha512)-[A-Za-z0-9+/=]+\"").matcher(tag);
            assertThat(integrity.find()).as("integrity 해시: %s", tag).isTrue();
            // 다른 출처 파일에 SRI 를 쓰려면 CORS 요청이어야 한다(없으면 브라우저가 파일을 막는다)
            assertThat(tag).as("crossorigin: %s", tag).contains("crossorigin=\"anonymous\"");
        }
    }
}
