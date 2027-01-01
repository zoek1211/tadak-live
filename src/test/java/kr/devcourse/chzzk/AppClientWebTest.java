package kr.devcourse.chzzk;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.jayway.jsonpath.JsonPath;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.context.WebApplicationContext;

/**
 * 앱 화면(#58·#117, SPEC-mobile-app.md 가정 6·9, 결정 7, SPEC-desktop-app.md 가정 5): User-Agent 의 앱 표시를 보고
 * 머리글의 "앱 받기"를 숨기고, iOS·데스크톱에서 "앱 목록으로" 막대를 보여 준다. 후원 영역은 휴대폰 앱에서 숨기고,
 * 데스크톱 앱에서는 결제 대신 브라우저로 여는 버튼을 둔다. 오류 화면(404·403)도 같은 레이아웃이다.
 */
class AppClientWebTest {

    static final String BROWSER = "Mozilla/5.0 (iPhone; CPU iPhone OS 18_7 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Mobile/15E148";
    static final String IOS_APP = BROWSER + " TadakLiveApp (ios)";
    static final String ANDROID_APP = "Mozilla/5.0 (Linux; Android 15; wv) AppleWebKit/537.36 TadakLiveApp (android)";
    static final String MAC_BROWSER = "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko)";
    static final String MACOS_APP = MAC_BROWSER + " TadakLiveApp (macos)";
    static final String WINDOWS_APP = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 TadakLiveApp (windows)";

    /** 후원 프래그먼트의 뿌리(fragments/donations.html). */
    static final String DONATIONS = "id=\"donations\"";
    /** "앱 목록으로" 막대. 앱 로컬 화면(iOS)으로 바로 이동한다(#55 에서 확인한 방식). */
    static final String BACK_BAR = "href=\"tauri://localhost/\"";
    /** Windows 앱의 막대. 앱 로컬 화면의 주소가 macOS·iOS 와 다르다(Tauri 가 Windows 에서는 사용자 스킴 대신 http 를 쓴다). */
    static final String WINDOWS_BACK_BAR = "href=\"http://tauri.localhost/\"";
    /** 막대 오른쪽의 "브라우저로 열기"(데스크톱 앱만). */
    static final String OPEN_IN_BROWSER = "브라우저로 열기";
    /** 앱 안에서 결제를 시작하는 버튼과 토스 결제창 스크립트. 데스크톱 앱 화면에는 둘 다 없어야 한다. */
    static final String PAY_BUTTON = "donation-submit";
    static final String TOSS_SCRIPT = "js.tosspayments.com";
    /** 머리글의 "앱 받기" 링크. 지원 화면 본문에도 같은 주소가 있어 머리글 모양으로 찾는다. */
    static final String HEADER_DOWNLOAD = "<a class=\"button button-ghost\" href=\"/download\">앱 받기</a>";
    /**
     * 머리글 로고 링크의 시작 부분(#116). 막대와 주소가 같아 BACK_BAR 로는 둘을 가를 수 없으므로 class 까지 넣어 로고만 찾는다.
     * iOS·데스크톱 앱은 막대처럼 앱 목록으로, 그 밖(브라우저·Android·앱 표시가 없는 옛 데스크톱 앱)은 웹 목록으로 간다.
     */
    static final String LOGO_TO_APP = "<a class=\"brand\" href=\"tauri://localhost/\"";
    static final String LOGO_TO_WEB = "<a class=\"brand\" href=\"/broadcasts\"";

    @TempDir
    static Path dataDir;

    @Nested
    @SpringBootTest
    class 화면 {

        @DynamicPropertySource
        static void properties(DynamicPropertyRegistry registry) {
            registry.add("chzzk.data-dir", () -> dataDir.resolve("mvc").toString());
            // 후원을 켜야 결제 버튼이 그려진다. 실제 토스는 부르지 않는다(주문을 만들지 않음)
            registry.add("chzzk.toss.client-key", () -> "test_ck_dummy");
            registry.add("chzzk.toss.secret-key", () -> "test_sk_dummy");
        }

        @Autowired
        WebApplicationContext context;

        MockMvc mvc;

        @BeforeEach
        void setUp() {
            mvc = TestWeb.mvc(context);
        }

        String page(String path, String userAgent) throws Exception {
            return page(path, userAgent, null);
        }

        /** session 이 있으면 로그인한 회원으로 연다. */
        String page(String path, String userAgent, MockHttpSession session) throws Exception {
            var request = get(path);
            if (session != null) {
                request.session(session);
            }
            if (userAgent != null) {
                request.header("User-Agent", userAgent);
            }
            var response = mvc.perform(request).andReturn().getResponse();
            assertThat(response.getStatus()).isEqualTo(200);
            return response.getContentAsString();
        }

        String recorded() throws Exception {
            MockHttpSession owner = MemberSessions.signUpAs(mvc, "방송주인");
            String url = mvc.perform(post("/broadcasts").session(owner).param("title", "녹화")
                            .param("videoUrl", "https://example.com/v.mp4"))
                    .andReturn().getResponse().getRedirectedUrl();
            return "/broadcasts/" + url.substring(url.lastIndexOf('/') + 1);
        }

        String live() throws Exception {
            MockHttpSession owner = MemberSessions.signUpAs(mvc, "라이브주인");
            String json = mvc.perform(post("/live").session(owner).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"title\":\"라이브\"}"))
                    .andReturn().getResponse().getContentAsString();
            return "/live/" + JsonPath.read(json, "$.id");
        }

        /** 불 피우기 화면은 이 값으로 카메라가 막혔을 때의 안내를 고른다(#184). 문구는 live-camera-blocked.test.ts 가 본다. */
        @Test
        void 불_피우기_화면은_어느_앱인지_적고_브라우저면_적지_않는다() throws Exception {
            MockHttpSession member = MemberSessions.signUpAs(mvc, "불피우는이");

            assertThat(page("/live/new", MACOS_APP, member)).contains("data-app=\"MACOS\"");
            assertThat(page("/live/new", WINDOWS_APP, member)).contains("data-app=\"WINDOWS\"");
            assertThat(page("/live/new", IOS_APP, member)).contains("data-app=\"IOS\"");
            assertThat(page("/live/new", MAC_BROWSER, member)).doesNotContain("data-app=");
            // 앱이 뒤로 가면 카메라가 멈춘다는 안내는 iPhone 앱에만
            assertThat(page("/live/new", IOS_APP, member)).contains("화면을 끄면 영상이 멈춰요");
            assertThat(page("/live/new", MACOS_APP, member)).doesNotContain("화면을 끄면 영상이 멈춰요");
        }

        @Test
        void User_Agent_가_없으면_후원_영역이_있고_막대는_없다() throws Exception {
            String html = page(recorded(), null);
            assertThat(html).contains(DONATIONS).doesNotContain(BACK_BAR);
        }

        @Test
        void 보통_브라우저는_지금처럼_후원_영역이_있고_막대는_없다() throws Exception {
            String html = page(live(), BROWSER);
            assertThat(html).contains(DONATIONS).doesNotContain(BACK_BAR);
        }

        @Test
        void iOS_앱은_두_시청_화면에_후원_영역이_없고_막대가_있다() throws Exception {
            for (String path : List.of(recorded(), live())) {
                String html = page(path, IOS_APP);
                assertThat(html).as(path).doesNotContain(DONATIONS).contains(BACK_BAR);
            }
        }

        @Test
        void Android_앱은_두_시청_화면에_후원_영역이_없고_막대도_없다() throws Exception {
            for (String path : List.of(recorded(), live())) {
                String html = page(path, ANDROID_APP);
                assertThat(html).as(path).doesNotContain(DONATIONS).doesNotContain(BACK_BAR);
            }
        }

        @Test
        void 데스크톱_앱은_플랫폼에_맞는_앱_목록_주소로_막대를_그린다() throws Exception {
            for (String path : List.of("/broadcasts", "/login", recorded(), live())) {
                assertThat(page(path, MACOS_APP)).as(path).contains(BACK_BAR, "앱 목록으로").doesNotContain(WINDOWS_BACK_BAR);
                assertThat(page(path, WINDOWS_APP)).as(path).contains(WINDOWS_BACK_BAR, "앱 목록으로").doesNotContain(BACK_BAR);
            }
        }

        @Test
        void 브라우저로_열기는_데스크톱_앱의_막대에만_있다() throws Exception {
            for (String app : List.of(MACOS_APP, WINDOWS_APP)) {
                // 새 창 요청(target=_blank)이라야 앱이 브라우저로 넘긴다. 빈 href 는 지금 화면의 주소다
                assertThat(page("/broadcasts", app)).as(app)
                        .containsPattern("<a [^>]*href=\"\" target=\"_blank\"[^>]*>" + OPEN_IN_BROWSER + "</a>");
            }
            for (String userAgent : List.of(BROWSER, IOS_APP, ANDROID_APP, MAC_BROWSER)) {
                assertThat(page("/broadcasts", userAgent)).as(userAgent).doesNotContain(OPEN_IN_BROWSER);
            }
        }

        @Test
        void 폼_제출의_결과_화면에서는_브라우저로_열기가_다시_열_수_있는_화면을_가리킨다() throws Exception {
            // 거절된 폼은 POST 주소(/reports, /broadcasts/{id}/comments)에서 그려진다. 브라우저는 그 주소를 GET 으로 열어 405 가 된다
            MockHttpSession member = MemberSessions.signUpAs(mvc, "거절된회원");
            String recorded = recorded();
            String id = recorded.substring(recorded.lastIndexOf('/') + 1);
            for (var request : List.of(
                    post(recorded + "/comments").param("body", " "),
                    post("/reports").param("type", "RECORDED").param("id", id),
                    post("/signup").param("loginId", "x").param("password", "x").param("nickname", "x"))) {
                var response = mvc.perform(request.session(member).header("User-Agent", MACOS_APP)).andReturn().getResponse();
                assertThat(response.getStatus()).isEqualTo(400);
                assertThat(response.getContentAsString()).contains(BACK_BAR)
                        .containsPattern("<a [^>]*href=\"/broadcasts\" target=\"_blank\"[^>]*>" + OPEN_IN_BROWSER + "</a>");
            }
        }

        @Test
        void 데스크톱_앱의_장작_넣기는_결제창_대신_그_방송을_브라우저로_연다() throws Exception {
            MockHttpSession viewer = MemberSessions.signUpAs(mvc, "데스크톱시청자");
            for (String path : List.of(recorded(), live())) {
                assertThat(page(path, MAC_BROWSER, viewer)).as("브라우저 " + path).contains(PAY_BUTTON, TOSS_SCRIPT);
                for (String app : List.of(MACOS_APP, WINDOWS_APP)) {
                    // 로그인하지 않아도 버튼은 보인다: 브라우저의 로그인은 앱과 따로라 어차피 거기서 로그인한다
                    for (MockHttpSession session : new MockHttpSession[] {viewer, null}) {
                        assertThat(page(path, app, session)).as(app + " " + path)
                                .contains(DONATIONS)
                                .containsPattern("href=\"" + path + "#donations\"\\s+target=\"_blank\"")
                                .doesNotContain(PAY_BUTTON).doesNotContain(TOSS_SCRIPT);
                    }
                }
            }
        }

        @Test
        void 자기_방송이면_데스크톱_앱에도_장작_넣기_버튼이_없다() throws Exception {
            MockHttpSession owner = MemberSessions.signUpAs(mvc, "자기방송");
            String url = mvc.perform(post("/broadcasts").session(owner).param("title", "내 녹화")
                            .param("videoUrl", "https://example.com/v.mp4"))
                    .andReturn().getResponse().getRedirectedUrl();
            String html = page("/broadcasts/" + url.substring(url.lastIndexOf('/') + 1), MACOS_APP, owner);
            assertThat(html).contains("이 방송에는 장작을 넣을 수 없어요.").doesNotContain("#donations\"");
        }

        @Test
        void 앱_표시가_없는_옛_데스크톱_앱은_지금처럼_브라우저로_본다() throws Exception {
            // 이미 설치된 앱은 표시 없이 웹 화면을 새 창으로 연다. 창을 닫으면 되니 막대가 필요 없고, 결제도 그 창에서 한다
            MockHttpSession viewer = MemberSessions.signUpAs(mvc, "옛앱시청자");
            String html = page(recorded(), MAC_BROWSER, viewer);
            assertThat(html).contains(DONATIONS, PAY_BUTTON, TOSS_SCRIPT, HEADER_DOWNLOAD, LOGO_TO_WEB)
                    .doesNotContain(BACK_BAR).doesNotContain(WINDOWS_BACK_BAR).doesNotContain(OPEN_IN_BROWSER);
        }

        @Test
        void 막대는_머리글에_있어_시청_화면_밖에서도_보인다() throws Exception {
            for (String path : List.of("/broadcasts", "/login", "/signup", "/terms")) {
                assertThat(page(path, IOS_APP)).as(path).contains(BACK_BAR).contains("앱 목록으로");
            }
        }

        @Test
        void 앱_안에서는_머리글의_앱_받기를_숨긴다() throws Exception {
            assertThat(page("/broadcasts", null)).contains(HEADER_DOWNLOAD);
            assertThat(page("/broadcasts", IOS_APP)).doesNotContain(HEADER_DOWNLOAD);
            assertThat(page("/broadcasts", ANDROID_APP)).doesNotContain(HEADER_DOWNLOAD);
            assertThat(page("/broadcasts", MACOS_APP)).doesNotContain(HEADER_DOWNLOAD);
            assertThat(page("/broadcasts", WINDOWS_APP)).doesNotContain(HEADER_DOWNLOAD);
        }

        @Test
        void 로고는_iOS_앱이면_앱_목록으로_간다() throws Exception {
            for (String path : List.of("/broadcasts", "/login", recorded())) {
                assertThat(page(path, IOS_APP)).as(path).contains(LOGO_TO_APP).doesNotContain(LOGO_TO_WEB);
            }
        }

        @Test
        void 로고는_데스크톱_앱이면_플랫폼에_맞는_앱_목록으로_간다() throws Exception {
            assertThat(page("/broadcasts", MACOS_APP)).contains(LOGO_TO_APP).doesNotContain(LOGO_TO_WEB);
            assertThat(page("/broadcasts", WINDOWS_APP))
                    .contains("<a class=\"brand\" href=\"http://tauri.localhost/\"").doesNotContain(LOGO_TO_WEB);
        }

        @Test
        void 로고는_브라우저와_Android_앱이면_지금처럼_웹_목록으로_간다() throws Exception {
            // Android 는 앱 로컬 출처를 확인한 뒤 정한다(#99). 그 전까지는 막대처럼 손대지 않는다
            for (String userAgent : new String[] {null, BROWSER, ANDROID_APP}) { // List.of 는 null 을 받지 않는다
                assertThat(page("/broadcasts", userAgent)).as(String.valueOf(userAgent))
                        .contains(LOGO_TO_WEB).doesNotContain(LOGO_TO_APP);
            }
        }

        /** 휴대폰 앱은 다시 보기를 누르면 이 화면으로 바로 온다. 여기서 웹 목록으로 가면 앱 안에 목록이 두 개 생긴다. */
        @Test
        void 시청_화면의_목록으로_버튼은_앱이면_앱_목록으로_간다() throws Exception {
            for (String path : List.of(recorded(), live())) {
                for (String userAgent : List.of(IOS_APP, MACOS_APP)) {
                    assertThat(page(path, userAgent)).as(path).contains("href=\"tauri://localhost/\">목록으로</a>");
                }
                assertThat(page(path, WINDOWS_APP)).as(path).contains("href=\"http://tauri.localhost/\">목록으로</a>");
                for (String userAgent : new String[] {null, BROWSER, ANDROID_APP}) { // List.of 는 null 을 받지 않는다
                    assertThat(page(path, userAgent)).as(path + " " + userAgent)
                            .contains("href=\"/broadcasts\">목록으로</a>");
                }
            }
        }

        /** 지운 뒤의 도착지. 앱 로컬 주소로는 서버가 리다이렉트하지 않고, 화면이 옮긴다(broadcasts/deleted.html). */
        @Test
        void 다시_보기를_지우면_앱은_앱_목록으로_브라우저는_웹_목록으로_간다() throws Exception {
            MockHttpSession owner = MemberSessions.signUpAs(mvc, "지울주인");
            for (var app : Map.of(IOS_APP, "tauri://localhost/", WINDOWS_APP, "http://tauri.localhost/").entrySet()) {
                var response = deleteNew(owner, app.getKey());
                assertThat(response.getStatus()).isEqualTo(200);
                assertThat(response.getContentAsString()).contains("id=\"to-app-list\" href=\"" + app.getValue() + "\"");
            }
            for (String userAgent : List.of(BROWSER, ANDROID_APP)) {
                assertThat(deleteNew(owner, userAgent).getRedirectedUrl()).as(userAgent).isEqualTo("/broadcasts");
            }
        }

        /** 다시 보기를 하나 올리고, 그 앱(브라우저)에서 지운 응답을 돌려준다. */
        MockHttpServletResponse deleteNew(MockHttpSession owner, String userAgent) throws Exception {
            String url = mvc.perform(post("/broadcasts").session(owner).param("title", "지울 녹화")
                            .param("videoUrl", "https://example.com/v.mp4"))
                    .andReturn().getResponse().getRedirectedUrl();
            return mvc.perform(post(url + "/delete").session(owner).header("User-Agent", userAgent))
                    .andReturn().getResponse();
        }

        @Test
        void 로고는_글자와_같은_이름에_목록이라는_뜻을_더한다() throws Exception {
            // 화면에 보이는 "타닥 라이브"를 이름 앞에 둔다: 음성 명령("타닥 라이브 눌러")이 보이는 글자로 찾을 수 있다(WCAG 2.5.3)
            assertThat(page("/broadcasts", IOS_APP)).contains("aria-label=\"타닥 라이브 목록\"");
        }

        @Test
        void 대소문자가_다른_표시는_앱으로_보지_않는다() throws Exception {
            String html = page(recorded(), BROWSER + " tadakliveapp (ios)");
            assertThat(html).contains(DONATIONS).doesNotContain(BACK_BAR).contains(HEADER_DOWNLOAD);
        }
    }

    /**
     * 후원을 시작하는 곳이 두 시청 화면뿐인지(스펙 결정 7의 경로 표). 앱 표시로 거절하는 서버 코드를 두지 않은 근거라,
     * 다른 템플릿이 후원 프래그먼트를 쓰거나 후원 주소를 부르기 시작하면 여기서 알린다.
     */
    @Test
    void 후원_프래그먼트와_주문_주소는_두_시청_화면에서만_쓴다() throws IOException {
        Path templates = Path.of("src/main/resources/templates");
        try (Stream<Path> files = Files.walk(templates)) {
            List<String> users = files.filter(p -> p.toString().endsWith(".html"))
                    .filter(p -> !p.endsWith(Path.of("fragments/donations.html")))
                    .filter(p -> {
                        try {
                            String html = Files.readString(p);
                            return html.contains("fragments/donations") || html.contains("/donations");
                        } catch (IOException e) {
                            throw new IllegalStateException(e);
                        }
                    })
                    .map(p -> templates.relativize(p).toString().replace('\\', '/'))
                    .sorted()
                    .toList();
            assertThat(users).containsExactly("broadcasts/detail.html", "live/watch.html");
        }
    }

    /**
     * 오류 화면: MockMvc 는 서블릿 컨테이너의 오류 전달(/error)을 흉내 내지 않으므로 실제 서버로 확인한다.
     * 오류가 나는 길은 셋이라 각각 본다: 매핑 없는 주소, 보안 필터 단계(CSRF 403, 컨트롤러를 거치지 않음),
     * 컨트롤러의 @ExceptionHandler(없는 방송 404·남의 방송 403). 마지막 길은 sendError 를 해야만 /error 로 간다.
     */
    @Nested
    @SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
    @Import(BoomConfig.class)
    class 오류_화면 {

        @DynamicPropertySource
        static void properties(DynamicPropertyRegistry registry) {
            registry.add("chzzk.data-dir", () -> dataDir.resolve("server").toString());
        }

        @LocalServerPort
        int port;

        /** CSRF 쿠키·헤더를 싣지 않는 맨 요청(TestLogin.Http 는 CSRF 를 자동으로 실어 403 을 만들 수 없다). */
        HttpResponse<String> send(String path, HttpRequest.BodyPublisher body, String method, String userAgent)
                throws Exception {
            HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                    .header("Accept", "text/html")
                    .method(method, body);
            if (userAgent != null) {
                request.header("User-Agent", userAgent);
            }
            return HttpClient.newHttpClient().send(request.build(), HttpResponse.BodyHandlers.ofString());
        }

        HttpResponse<String> notFound(String userAgent) throws Exception {
            return send("/no-such-page", HttpRequest.BodyPublishers.noBody(), "GET", userAgent);
        }

        /** CSRF 토큰 없는 POST: Spring Security 필터가 403 을 낸다(컨트롤러에 닿지 않음). */
        HttpResponse<String> forbidden(String userAgent) throws Exception {
            return send("/logout", HttpRequest.BodyPublishers.noBody(), "POST", userAgent);
        }

        @Test
        void 없는_주소는_우리_레이아웃의_오류_화면이다() throws Exception {
            HttpResponse<String> response = notFound(null);
            assertThat(response.statusCode()).isEqualTo(404);
            assertThat(response.body()).contains("페이지를 찾을 수 없어요", "class=\"site-header\"")
                    .doesNotContain("Whitelabel").doesNotContain(BACK_BAR);
        }

        @Test
        void iOS_앱이면_없는_주소의_오류_화면에도_막대와_앱_목록_로고가_있다() throws Exception {
            HttpResponse<String> response = notFound(IOS_APP);
            assertThat(response.statusCode()).isEqualTo(404);
            // 오류 화면은 컨트롤러를 거치지 않아 모델 값이 빠지기 쉽다. 로고 조건만 바뀌어도(예: Android 추가, #99) 여기서 알린다
            assertThat(response.body()).contains(BACK_BAR, LOGO_TO_APP);
        }

        @Test
        void 데스크톱_앱이면_오류_화면에도_막대가_있다() throws Exception {
            assertThat(notFound(MACOS_APP).body()).contains(BACK_BAR, LOGO_TO_APP, OPEN_IN_BROWSER);
            assertThat(notFound(WINDOWS_APP).body()).contains(WINDOWS_BACK_BAR, OPEN_IN_BROWSER);
        }

        @Test
        void 보안_필터의_403도_오류_화면이고_iOS_앱이면_막대와_앱_목록_로고가_있다() throws Exception {
            HttpResponse<String> response = forbidden(IOS_APP);
            assertThat(response.statusCode()).isEqualTo(403);
            assertThat(response.body()).contains("이건 할 수 없어요", BACK_BAR, LOGO_TO_APP).doesNotContain("Whitelabel");
        }

        @Test
        void 보안_필터의_403_도_브라우저에는_막대가_없다() throws Exception {
            HttpResponse<String> response = forbidden(BROWSER);
            assertThat(response.statusCode()).isEqualTo(403);
            assertThat(response.body()).contains("이건 할 수 없어요", LOGO_TO_WEB).doesNotContain(BACK_BAR);
        }

        @Test
        void 없는_녹화방송과_라이브도_오류_화면이고_iOS_앱이면_막대가_있다() throws Exception {
            for (String path : List.of("/broadcasts/999999", "/live/999999")) {
                HttpResponse<String> response = send(path, HttpRequest.BodyPublishers.noBody(), "GET", IOS_APP);
                assertThat(response.statusCode()).as(path).isEqualTo(404);
                assertThat(response.body()).as(path).contains("페이지를 찾을 수 없어요", BACK_BAR);
            }
        }

        @Test
        void 남의_녹화방송_수정_화면은_403_오류_화면이고_iOS_앱이면_막대가_있다() throws Exception {
            TestLogin.Http owner = TestLogin.member(port);
            HttpResponse<String> created = owner.send(owner.request("/broadcasts")
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .POST(HttpRequest.BodyPublishers.ofString("title=owned&videoUrl=https://example.com/v.mp4")));
            String location = created.headers().firstValue("Location").orElseThrow();
            String id = location.substring(location.lastIndexOf('/') + 1);

            TestLogin.Http other = TestLogin.member(port);
            HttpResponse<String> response = other.send(other.request("/broadcasts/" + id + "/edit")
                    .header("Accept", "text/html").header("User-Agent", IOS_APP).GET());

            assertThat(response.statusCode()).isEqualTo(403);
            // CSRF 403 과 같은 화면이라, 남의 것을 바꾸려 한 경우에도 맞는 안내여야 한다(새로 고침만 권하지 않는다)
            assertThat(response.body()).contains("이건 할 수 없어요", "다른 사람의 방송이나 댓글", BACK_BAR);
        }

        @Test
        void JSON_요청의_404_는_HTML_오류_화면이_아니다() throws Exception {
            HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/broadcasts/999999/comments"))
                    .header("Accept", "application/json").GET().build();
            HttpResponse<String> response = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
            assertThat(response.statusCode()).isEqualTo(404);
            assertThat(response.body()).doesNotContain("<html");
        }

        @Test
        void 처리하지_못한_예외는_500_오류_화면이고_예외_메시지는_보이지_않는다() throws Exception {
            HttpResponse<String> response = send(BoomConfig.PATH, HttpRequest.BodyPublishers.noBody(), "GET", IOS_APP);
            assertThat(response.statusCode()).isEqualTo(500);
            assertThat(response.body()).contains("문제가 생겼어요", BACK_BAR).doesNotContain(BoomConfig.SECRET);
        }
    }

    /**
     * 500 분기를 일으키는 테스트 전용 컨트롤러. @TestConfiguration 안의 클래스는 다른 테스트의 컴포넌트 스캔에서 빠지고,
     * 이 테스트가 @Import 할 때만 설정 클래스의 멤버 클래스로 등록된다(@Bean 으로 또 등록하면 같은 매핑이 둘이 되어 실패한다).
     */
    @TestConfiguration
    static class BoomConfig {

        static final String PATH = "/test-only/boom";
        static final String SECRET = "내부-비밀-메시지";

        @Controller
        static class BoomController {

            @GetMapping(PATH)
            String boom() {
                throw new IllegalStateException(SECRET);
            }
        }
    }
}
