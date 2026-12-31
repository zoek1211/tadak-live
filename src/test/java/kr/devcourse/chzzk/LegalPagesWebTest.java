package kr.devcourse.chzzk;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import java.nio.file.Path;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.context.WebApplicationContext;

/**
 * 개인정보처리방침(GET /privacy)·지원(GET /support) 페이지: 비로그인 공개. 계약: SPEC-legal-pages.md
 * 처리방침 문구는 코드가 실제로 저장하는 것과 같아야 하므로(스펙 가정 2~4), 핵심 사실을 문구 그대로 확인한다.
 */
class LegalPagesWebTest {

    @TempDir
    static Path dataDir;

    /** 비로그인으로 열어 200인지 확인하고 HTML을 돌려준다. */
    static String page(WebApplicationContext context, String path) throws Exception {
        MvcResult result = TestWeb.mvc(context).perform(get(path)).andReturn();
        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        return result.getResponse().getContentAsString();
    }

    /** 배포 기본값: 연락 이메일 support@zoek.im, 탈퇴 기능 꺼짐. */
    @Nested
    @SpringBootTest
    class 기본_설정 {

        @DynamicPropertySource
        static void properties(DynamicPropertyRegistry registry) {
            registry.add("chzzk.data-dir", () -> dataDir.resolve("default").toString());
        }

        @Autowired
        WebApplicationContext context;

        @Test
        void 처리방침이_비로그인으로_열린다() throws Exception {
            assertThat(page(context, "/privacy")).contains("<title>개인정보처리방침 · 타닥 라이브</title>");
        }

        @Test
        void 처리방침에_실제로_저장하는_항목이_있다() throws Exception {
            String html = page(context, "/privacy");
            assertThat(html).contains("아이디", "닉네임", "가입 시각");
            // 비밀번호는 원문이 아니라 해시만 저장한다는 사실을 적는다.
            assertThat(html).contains("BCrypt", "원문은 저장하지 않습니다");
            assertThat(html).contains("세션 쿠키", "JSESSIONID", "XSRF-TOKEN");
            assertThat(html).contains("remember-me", "30일");
            // 라이브 영상은 서버에 남지 않는다(WebRTC P2P).
            assertThat(html).contains("라이브 영상·음성은 서버에 저장하지 않습니다");
            assertThat(html).contains("접속 기록(access log)을 따로 남기도록 설정하지 않습니다");
        }

        @Test
        void 처리방침에_차단_항목이_있다() throws Exception {
            // 차단을 저장하기 시작하는 PR 이 표에 함께 적는다(SPEC-ugc-moderation.md 가정 9)
            assertThat(page(context, "/privacy")).contains("차단한 회원, 차단된 회원, 차단 시각");
        }

        @Test
        void 처리방침에_이용_정지_시각과_운영자_처분_기록이_있다() throws Exception {
            String html = page(context, "/privacy");
            // 이용 정지를 저장하기 시작하는 PR 이 표에 함께 적는다(SPEC-ugc-moderation.md 가정 9)
            assertThat(html).contains("이용 정지 시각");
            // 운영자 처분(정지·대리 탈퇴)의 감사 기록이 실행 기록에 남는다는 것도 알린다
            assertThat(html).contains("회원 번호, 처리 시각이 서버 실행 기록에 남습니다");
        }

        @Test
        void 탈퇴_기능이_꺼져_있으면_정지된_회원의_대리_탈퇴를_약속하지_않는다() throws Exception {
            // 대리 탈퇴도 탈퇴 스위치를 따른다. 꺼진 동안은 "탈퇴 기능을 준비하고 있습니다 … 이메일로 요청"이 모두에게 해당한다
            assertThat(page(context, "/privacy")).doesNotContain("이용이 정지된 회원은 로그인할 수 없으므로");
            assertThat(page(context, "/support")).doesNotContain("이용이 정지됐는데 탈퇴하려면?");
        }

        @Test
        void 처리방침에_위탁과_국외_이전이_있다() throws Exception {
            String html = page(context, "/privacy");
            assertThat(html).contains("토스페이먼츠", "테스트 결제");
            assertThat(html).contains("Oracle", "싱가포르");
        }

        @Test
        void 처리방침에_보유_기간이_스펙_문구대로_있다() throws Exception {
            String html = page(context, "/privacy");
            assertThat(html).contains("5년 이상 보관", "자동으로 지우지 않습니다");
        }

        @Test
        void 탈퇴_기능이_꺼져_있으면_아직_없는_처리_범위를_약속하지_않는다() throws Exception {
            // 처리 범위는 #67~#69가 들어가야 사실이 된다
            assertThat(page(context, "/privacy")).doesNotContain("익명화해 남깁니다");
        }

        @Test
        void TURN을_설정하지_않으면_중계_서버를_적지_않는다() throws Exception {
            assertThat(page(context, "/privacy")).doesNotContain("TURN", "Cloudflare");
        }

        @Test
        void 처리방침에_이용자_권리와_연락처와_시행일이_있다() throws Exception {
            String html = page(context, "/privacy");
            assertThat(html).contains("이용자의 권리", "개인정보 보호책임자");
            assertThat(html).contains("mailto:support@zoek.im");
            assertThat(html).contains("2026년 12월 31일");
        }

        @Test
        void 탈퇴_기능이_꺼져_있으면_이메일로_요청하라고_안내한다() throws Exception {
            for (String path : new String[] {"/privacy", "/support"}) {
                String html = page(context, path);
                assertThat(html).as(path).contains("탈퇴 기능을 준비하고 있습니다");
                // 꺼져 있는 동안 /account 는 탈퇴 링크가 없으므로 그쪽으로 안내하지 않는다.
                assertThat(html).as(path).doesNotContain("href=\"/account\"");
            }
        }

        @Test
        void 지원_페이지는_배포_확인용으로_탈퇴_꺼짐_표시를_단다() throws Exception {
            // deploy.yml 의 smoke test 가 문구 대신 이 표시를 본다. 이름을 바꾸면 그 워크플로도 같이 고쳐야 한다
            assertThat(page(context, "/support")).contains("data-account-deletion=\"off\"")
                    .doesNotContain("data-account-deletion=\"on\"");
        }

        @Test
        void 이용약관이_비로그인으로_열리고_무관용과_신고_처리와_제재를_적는다() throws Exception {
            String html = page(context, "/terms");
            assertThat(html).contains("<title>이용약관 · 타닥 라이브</title>");
            // 스펙 가정 5: 금지 콘텐츠, 부적절한 콘텐츠·괴롭힘 무관용, 신고는 24시간 안 확인, 위반 시 삭제·정지
            assertThat(html).contains("금지하는 콘텐츠", "괴롭힘");
            assertThat(html).contains("부적절한 콘텐츠와 괴롭힘은 용납하지 않습니다");
            assertThat(html).contains("24시간 안에 확인");
            assertThat(html).contains("삭제", "이용을 정지");
            assertThat(html).contains("mailto:support@zoek.im", "2026년 12월 31일");
        }

        @Test
        void 지원_페이지에_연락처와_처리방침과_앱_받기_링크가_있다() throws Exception {
            String html = page(context, "/support");
            assertThat(html).contains("<title>지원 · 타닥 라이브</title>");
            assertThat(html).contains("mailto:support@zoek.im");
            assertThat(html).contains("href=\"/privacy\"", "href=\"/download\"");
            assertThat(html).contains("신고");
        }
    }

    /** 설정을 바꾸면 페이지가 따라 바뀐다: 연락 이메일·시행일은 템플릿에 직접 쓰지 않는다. */
    @Nested
    @SpringBootTest
    class 바꾼_설정 {

        @DynamicPropertySource
        static void properties(DynamicPropertyRegistry registry) {
            registry.add("chzzk.data-dir", () -> dataDir.resolve("custom").toString());
            registry.add("chzzk.legal.contact-email", () -> "help@example.com");
            registry.add("chzzk.legal.effective-date", () -> "2027-01-02");
            registry.add("chzzk.account.deletion-enabled", () -> "true");
            registry.add("chzzk.turn.key-id", () -> "test-key-id");
            registry.add("chzzk.turn.api-token", () -> "test-token");
        }

        @Autowired
        WebApplicationContext context;

        @Test
        void 연락_이메일과_시행일이_설정_값으로_나온다() throws Exception {
            for (String path : new String[] {"/privacy", "/support"}) {
                String html = page(context, path);
                assertThat(html).as(path).contains("mailto:help@example.com");
                assertThat(html).as(path).doesNotContain("support@zoek.im");
            }
            assertThat(page(context, "/privacy")).contains("2027년 1월 2일");
        }

        @Test
        void 탈퇴_기능이_켜져_있으면_계정_화면으로_안내한다() throws Exception {
            for (String path : new String[] {"/privacy", "/support"}) {
                String html = page(context, path);
                assertThat(html).as(path).contains("href=\"/account\"");
                assertThat(html).as(path).doesNotContain("탈퇴 기능을 준비하고 있습니다");
            }
        }

        @Test
        void 탈퇴_기능이_켜져_있으면_정지된_회원이_탈퇴를_요청하는_방법을_알린다() throws Exception {
            // 정지된 회원은 로그인할 수 없어 스스로 탈퇴할 수 없다: 이메일로 요청하면 운영자가 처리한다(SPEC-ugc-moderation.md 가정 7)
            assertThat(page(context, "/privacy")).contains("이용이 정지된 회원은 로그인할 수 없으므로", "탈퇴를 요청하면");
            assertThat(page(context, "/support")).contains("이용이 정지됐는데 탈퇴하려면?", "이용이 정지된 회원은 로그인할 수 없습니다");
        }

        @Test
        void 지원_페이지는_배포_확인용으로_탈퇴_켜짐_표시를_단다() throws Exception {
            // deploy.yml 의 smoke test 가 문구 대신 이 표시를 본다. 이름을 바꾸면 그 워크플로도 같이 고쳐야 한다
            assertThat(page(context, "/support")).contains("data-account-deletion=\"on\"")
                    .doesNotContain("data-account-deletion=\"off\"");
        }

        @Test
        void 탈퇴_기능이_켜져_있으면_처리_범위를_스펙_문구대로_적는다() throws Exception {
            // 스펙 가정 4: 지움 / 익명화해 남김 / 남김
            assertThat(page(context, "/privacy")).contains("지웁니다", "익명화해 남깁니다", "탈퇴한 회원");
        }

        @Test
        void TURN을_설정하면_영상이_중계_서버를_거칠_수_있다고_적는다() throws Exception {
            assertThat(page(context, "/privacy")).contains("Cloudflare의 중계 서버(TURN)를 거쳐 전달됩니다", "라이브 중계", "Cloudflare(Realtime TURN)");
        }
    }
}
