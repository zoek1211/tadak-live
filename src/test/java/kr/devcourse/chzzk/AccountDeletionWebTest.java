package kr.devcourse.chzzk;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.concurrent.atomic.AtomicInteger;
import kr.devcourse.chzzk.broadcast.RecordedBroadcastService;
import kr.devcourse.chzzk.comment.BroadcastKind;
import kr.devcourse.chzzk.comment.CommentService;
import kr.devcourse.chzzk.donation.DonationKind;
import kr.devcourse.chzzk.donation.DonationService;
import kr.devcourse.chzzk.donation.PaymentResult;
import kr.devcourse.chzzk.live.LiveBroadcastService;
import kr.devcourse.chzzk.member.AccountDeletionService;
import kr.devcourse.chzzk.member.Member;
import kr.devcourse.chzzk.member.MemberDeleting;
import kr.devcourse.chzzk.member.MemberService;
import kr.devcourse.chzzk.video.VideoStorage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.context.event.EventListener;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.context.WebApplicationContext;

/**
 * 회원 탈퇴(SPEC-account-deletion.md) 웹 테스트. 탈퇴 기능은 설정 chzzk.account.deletion-enabled 로 켜고 끈다(기본 꺼짐):
 * 작업마다 병합하면 바로 배포되므로, 방송 정리·세션 끊기가 다 들어가기 전에는 탈퇴 입구를 숨긴다(스펙 가정 5).
 * 그래서 꺼진 경우와 켜진 경우를 서로 다른 스프링 컨텍스트(중첩 클래스)로 확인한다.
 */
class AccountDeletionWebTest {

    private static final AtomicInteger SEQ = new AtomicInteger();
    static final String PASSWORD = "password1";
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    @TempDir
    static Path dataDir;

    /** 아이디가 다른 테스트와 겹치지 않게 번호를 붙인다(가입 규칙: 영문 소문자·숫자 4~20자). */
    static String newLoginId() {
        return "acct" + SEQ.incrementAndGet() + "x";
    }

    /** 가입하고(가입하면 바로 로그인된다) 그 세션을 돌려준다. */
    static MockHttpSession signUp(MockMvc mvc, String loginId, String nickname) throws Exception {
        return (MockHttpSession) mvc.perform(signUpRequest(loginId, nickname))
                .andReturn().getRequest().getSession(false);
    }

    static MockHttpServletRequestBuilder signUpRequest(String loginId, String nickname) {
        return post("/signup").param("loginId", loginId).param("password", PASSWORD).param("nickname", nickname)
                .param("agreeTerms", "true");
    }

    /**
     * 모듈 경계(스펙 가정 6): 댓글·후원·방송 모듈은 이미 member 를 import 하므로, member 가 그 모듈들을 import 하면 순환이 생긴다.
     * 탈퇴 정리는 MemberDeleting 이벤트로만 알린다. 누가 서비스를 직접 부르려고 import 를 더하면 여기서 알린다.
     */
    @Test
    void 회원_모듈은_댓글_후원_방송_모듈을_import_하지_않는다() throws Exception {
        Path memberSources = Path.of("src/main/java/kr/devcourse/chzzk/member");
        try (var files = java.nio.file.Files.list(memberSources)) {
            for (Path file : files.filter(f -> f.toString().endsWith(".java")).toList()) {
                assertThat(java.nio.file.Files.readString(file)).as(file.toString())
                        .doesNotContainPattern("import kr\\.devcourse\\.chzzk\\.(comment|donation|live|broadcast)\\.");
            }
        }
    }

    /** 탈퇴 기능이 꺼진 기본 설정. 내 정보 화면은 보이되 탈퇴 입구는 없다. */
    @Nested
    @SpringBootTest
    class 탈퇴가_꺼져_있으면 {

        @DynamicPropertySource
        static void properties(DynamicPropertyRegistry registry) {
            registry.add("chzzk.data-dir", () -> dataDir.resolve("off").toString());
        }

        @Autowired
        WebApplicationContext context;

        MockMvc mvc;

        @BeforeEach
        void setUp() {
            mvc = TestWeb.mvc(context);
        }

        @Test
        void 비로그인으로_내_정보를_열면_로그인_화면으로_간다() throws Exception {
            mvc.perform(get("/account"))
                    .andExpect(status().is3xxRedirection())
                    .andExpect(redirectedUrl("/login"));
        }

        @Test
        void 내_정보에_아이디_닉네임_가입일이_보인다() throws Exception {
            String loginId = newLoginId();
            // 가입일은 서비스 기준 시간대(한국)의 날짜로 보인다. 가입이 자정을 걸칠 수 있으므로 가입 전·후의 날짜를 모두 구해
            // 둘 중 하나가 보이면 통과시킨다(가입 뒤에만 구하면 23:59:59 가입 → 00:00:00 계산일 때 어긋나 가끔 실패한다)
            String before = LocalDate.now(SEOUL).toString();
            MockHttpSession me = signUp(mvc, loginId, "정보보기");
            String after = LocalDate.now(SEOUL).toString();

            String html = mvc.perform(get("/account").session(me))
                    .andExpect(status().isOk())
                    .andExpect(content().string(containsString(loginId)))
                    .andExpect(content().string(containsString("정보보기")))
                    .andReturn().getResponse().getContentAsString();
            assertThat(html).containsAnyOf(before, after);
        }

        @Test
        void 비로그인으로_내_정보_아래_경로를_열어도_로그인_화면으로_간다() throws Exception {
            // 보안 필터는 컨트롤러를 찾기 전에 돈다: 탈퇴 경로(#67)가 기댈 /account/** 규칙을 지금 고정한다
            mvc.perform(get("/account/delete")).andExpect(redirectedUrl("/login"));
        }

        @Test
        void 탈퇴가_꺼져_있으면_내_정보에_탈퇴_링크가_없다() throws Exception {
            MockHttpSession me = signUp(mvc, newLoginId(), "링크없음");

            mvc.perform(get("/account").session(me))
                    .andExpect(status().isOk())
                    .andExpect(content().string(not(containsString("/account/delete"))));
        }

        @Test
        void 탈퇴가_꺼져_있으면_탈퇴_화면과_처리는_없는_주소다() throws Exception {
            MockHttpSession me = signUp(mvc, newLoginId(), "주소없음");

            mvc.perform(get("/account/delete").session(me)).andExpect(status().isNotFound());
            mvc.perform(post("/account/delete").session(me).param("password", PASSWORD))
                    .andExpect(status().isNotFound());
            // 404 가 났을 뿐 아무것도 바뀌지 않았다: 그 세션으로 여전히 내 정보가 열린다
            mvc.perform(get("/account").session(me)).andExpect(status().isOk());
        }

        @Test
        void 머리글의_닉네임은_내_정보_링크다() throws Exception {
            MockHttpSession me = signUp(mvc, newLoginId(), "머리글닉");

            String html = mvc.perform(get("/broadcasts").session(me))
                    .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
            // 보장하려는 것만 본다: class 가 member-name 이고 /account 로 가며 글자가 닉네임인 링크. 속성 순서·다른 속성에는 기대지 않는다
            assertThat(html).containsPattern("<a(?=[^>]*class=\"member-name\")(?=[^>]*href=\"/account\")[^>]*>머리글닉</a>");
        }
    }

    /**
     * 탈퇴 도중 실패를 일으키는 테스트 전용 리스너. 다른 도메인 리스너(댓글·후원)가 먼저 돌아 데이터를 지운 뒤
     * 실패하도록 가장 늦게 돈다: 그래도 한 트랜잭션이라 앞에서 지운 것까지 모두 되돌려져야 한다(스펙 가정 6).
     */
    @TestConfiguration
    static class FailingListener {

        /** 이 회원의 탈퇴일 때만 실패한다. 다른 테스트의 탈퇴에는 영향을 주지 않는다. */
        static volatile Long failFor;

        @EventListener
        @Order(Ordered.LOWEST_PRECEDENCE)
        void onMemberDeleting(MemberDeleting event) {
            if (event.memberId().equals(failFor)) {
                throw new IllegalStateException("테스트용 실패");
            }
        }
    }

    /**
     * 영상 파일 삭제를 일부러 실패시킬 수 있는 보관소. 커밋 뒤 파일 삭제가 실패해도 탈퇴 응답과 다른 커밋 뒤 작업(라이브 종료 알림 등)이
     * 막히지 않는지 보려고 쓴다. 플래그가 꺼져 있으면 진짜 보관소와 똑같이 동작한다.
     */
    @TestConfiguration
    static class FailingVideoStorage {

        /** true 면 delete 가 예외를 던진다. */
        static volatile boolean failDeletes;

        @Bean
        @Primary
        VideoStorage failingVideoStorage(@Value("${chzzk.storage.video-dir}") Path directory) {
            return new VideoStorage(directory) {
                @Override
                public void delete(String storedName) {
                    if (failDeletes) {
                        throw new UncheckedIOException("테스트용 파일 삭제 실패", new IOException());
                    }
                    super.delete(storedName);
                }
            };
        }
    }

    /** 탈퇴 기능을 켠 설정(#70 에서 운영에도 켠다). */
    @Nested
    @SpringBootTest(properties = "chzzk.account.deletion-enabled=true")
    @Import({FakePaymentGateway.Config.class, FailingListener.class, FailingVideoStorage.class})
    class 탈퇴가_켜져_있으면 {

        @DynamicPropertySource
        static void properties(DynamicPropertyRegistry registry) {
            registry.add("chzzk.data-dir", () -> dataDir.resolve("on").toString());
        }

        @Autowired
        WebApplicationContext context;
        @Autowired
        FakePaymentGateway gateway;
        @Autowired
        MemberService members;
        @Autowired
        CommentService comments;
        @Autowired
        DonationService donations;
        @Autowired
        AccountDeletionService accountDeletion;
        @Autowired
        UserDetailsService userDetails;
        @Autowired
        RecordedBroadcastService recordedBroadcasts;
        @Autowired
        LiveBroadcastService lives;
        /** 비밀번호 해시는 member 패키지 밖에서 읽을 수 없어(getPasswordHash 는 패키지 전용) DB 컬럼을 직접 읽는다. */
        @Autowired
        JdbcTemplate jdbc;
        @Autowired
        PasswordEncoder passwordEncoder;

        MockMvc mvc;

        @BeforeEach
        void setUp() {
            mvc = TestWeb.mvc(context);
            gateway.reset();
        }

        @AfterEach
        void tearDown() {
            FailingListener.failFor = null;
            FailingVideoStorage.failDeletes = false;
        }

        MockHttpServletRequestBuilder deleteWith(MockHttpSession session, String password) {
            return post("/account/delete").session(session).param("password", password);
        }

        Member member(String loginId) {
            return members.findByLoginId(loginId).orElseThrow();
        }

        /** session 회원의 녹화방송을 등록하고 id 를 돌려준다. */
        Long recordedBy(MockHttpSession owner) throws Exception {
            String url = mvc.perform(post("/broadcasts").session(owner).param("title", "녹화")
                            .param("videoUrl", "https://example.com/v.mp4"))
                    .andReturn().getResponse().getRedirectedUrl();
            return Long.valueOf(url.substring(url.lastIndexOf('/') + 1));
        }

        /** session 회원이 영상 파일을 올려 녹화방송을 등록하고 id 를 돌려준다. */
        Long uploadedBy(MockHttpSession owner) throws Exception {
            String url = mvc.perform(multipart("/broadcasts").session(owner)
                            .file(new MockMultipartFile("videoFile", "clip.mp4", "video/mp4", new byte[] {1, 2, 3}))
                            .param("title", "올린 영상"))
                    .andReturn().getResponse().getRedirectedUrl();
            return Long.valueOf(url.substring(url.lastIndexOf('/') + 1));
        }

        /** 녹화방송에 올린 영상 파일의 경로(이 컨텍스트의 chzzk.data-dir/videos 아래). */
        Path videoFileOf(Long recordedId) {
            return dataDir.resolve("on").resolve("videos").resolve(recordedBroadcasts.find(recordedId).getVideoLocation());
        }

        /** session 회원이 라이브 방송을 시작하고(방송 중) id 를 돌려준다. */
        Long liveBy(MockHttpSession owner) throws Exception {
            String json = mvc.perform(post("/live").session(owner).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"title\":\"라이브\"}"))
                    .andReturn().getResponse().getContentAsString();
            return ((Number) JsonPath.read(json, "$.id")).longValue();
        }

        boolean recordedExists(Long id) {
            return recordedBroadcasts.list().stream().anyMatch(b -> b.getId().equals(id));
        }

        void comment(MockHttpSession author, Long recordedId, String body) throws Exception {
            mvc.perform(post("/broadcasts/" + recordedId + "/comments").session(author).param("body", body))
                    .andExpect(status().is3xxRedirection());
        }

        /** 녹화방송 댓글 본문들(누가 보든 같다). */
        java.util.List<String> commentBodies(Long recordedId) {
            return comments.list(BroadcastKind.RECORDED, recordedId, null).stream()
                    .map(CommentService.CommentView::body).toList();
        }

        /** 후원 주문을 만든다(승인 전, PENDING). */
        String order(MockHttpSession donor, Long recordedId, long amount, String message) throws Exception {
            String json = mvc.perform(post("/donations").session(donor).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"kind\":\"RECORDED\",\"broadcastId\":" + recordedId + ",\"amount\":" + amount
                                    + ",\"message\":\"" + message + "\"}"))
                    .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
            return JsonPath.read(json, "$.orderId");
        }

        /** 주문을 만들고 결제창 성공 리다이렉트로 확정한다. */
        void donate(MockHttpSession donor, Long recordedId, long amount, String message, String paymentKey) throws Exception {
            String orderId = order(donor, recordedId, amount, message);
            mvc.perform(successRedirect(donor, orderId, amount, paymentKey)).andExpect(status().isOk());
        }

        MockHttpServletRequestBuilder successRedirect(MockHttpSession donor, String orderId, long amount, String paymentKey) {
            return get("/donations/success").session(donor).param("paymentKey", paymentKey)
                    .param("orderId", orderId).param("amount", String.valueOf(amount));
        }

        @Test
        void 내_정보에_회원_탈퇴_링크가_있다() throws Exception {
            MockHttpSession me = signUp(mvc, newLoginId(), "링크있음");

            mvc.perform(get("/account").session(me))
                    .andExpect(status().isOk())
                    .andExpect(content().string(containsString("href=\"/account/delete\"")))
                    .andExpect(content().string(containsString("회원 탈퇴")));
        }

        @Test
        void 비로그인으로_탈퇴_화면을_열면_로그인_화면으로_간다() throws Exception {
            mvc.perform(get("/account/delete")).andExpect(redirectedUrl("/login"));
        }

        @Test
        void 탈퇴_화면은_지워지는_것과_남는_것을_알리고_비밀번호를_받는다() throws Exception {
            MockHttpSession me = signUp(mvc, newLoginId(), "안내보기");

            mvc.perform(get("/account/delete").session(me))
                    .andExpect(status().isOk())
                    .andExpect(content().string(containsString("댓글")))
                    .andExpect(content().string(containsString("탈퇴한 회원")))
                    .andExpect(content().string(containsString("type=\"password\"")));
        }

        @Test
        void 비밀번호가_틀리면_400과_오류를_보이고_아무것도_바꾸지_않는다() throws Exception {
            String loginId = newLoginId();
            MockHttpSession me = signUp(mvc, loginId, "틀린비번");
            Long recordedId = recordedBy(signUp(mvc, newLoginId(), "방송주인"));
            comment(me, recordedId, "남아야 하는 댓글");

            mvc.perform(deleteWith(me, "wrong-password"))
                    .andExpect(status().isBadRequest())
                    .andExpect(content().string(containsString("비밀번호가 올바르지 않습니다")));

            assertThat(member(loginId).getNickname()).isEqualTo("틀린비번");
            assertThat(member(loginId).getDeletedAt()).isNull();
            assertThat(commentBodies(recordedId)).contains("남아야 하는 댓글");
            mvc.perform(get("/account").session(me)).andExpect(status().isOk());
        }

        @Test
        void 비밀번호를_4번_틀려도_다시_입력할_수_있고_5번째에_로그아웃된다() throws Exception {
            String loginId = newLoginId();
            MockHttpSession me = signUp(mvc, loginId, "다섯번");

            for (int i = 1; i <= 4; i++) {
                mvc.perform(deleteWith(me, "wrong" + i)).andExpect(status().isBadRequest());
            }
            mvc.perform(get("/account/delete").session(me)).andExpect(status().isOk());

            // CSRF 쿠키도 지운다: 뒤로 가기로 되살아난 옛 화면이 이 쿠키로 로그아웃을 안다(#187)
            mvc.perform(deleteWith(me, "wrong5")).andExpect(redirectedUrl("/login?locked"))
                    .andExpect(cookie().maxAge("XSRF-TOKEN", 0));

            // 세션이 끝났다: 같은 세션으로는 로그인 화면으로 간다. 탈퇴는 일어나지 않았다
            mvc.perform(get("/account").session(me)).andExpect(redirectedUrl("/login"));
            assertThat(member(loginId).getDeletedAt()).isNull();
            mvc.perform(get("/login").param("locked", ""))
                    .andExpect(content().string(containsString("비밀번호를 여러 번 틀려서 로그아웃했어요")));
        }

        @Test
        void 탈퇴하면_로그아웃되고_옛_아이디로_로그인할_수_없으며_같은_아이디로_다시_가입할_수_있다() throws Exception {
            String loginId = newLoginId();
            MockHttpSession me = signUp(mvc, loginId, "떠나는이");
            Long memberId = member(loginId).getId();

            // CSRF 쿠키도 지운다: 뒤로 가기로 되살아난 옛 "내 정보"가 이 쿠키로 로그아웃을 안다(#187)
            mvc.perform(deleteWith(me, PASSWORD)).andExpect(redirectedUrl("/broadcasts?deleted"))
                    .andExpect(cookie().maxAge("XSRF-TOKEN", 0));

            mvc.perform(get("/account").session(me)).andExpect(redirectedUrl("/login"));
            mvc.perform(post("/login").param("username", loginId).param("password", PASSWORD))
                    .andExpect(redirectedUrl("/login?error"));
            mvc.perform(signUpRequest(loginId, "다시온이")).andExpect(redirectedUrl("/"));
            // 다시 가입한 사람은 새 회원이다(옛 회원 번호를 이어받지 않는다)
            assertThat(member(loginId).getId()).isNotEqualTo(memberId);
            mvc.perform(get("/broadcasts").param("deleted", ""))
                    .andExpect(content().string(containsString("탈퇴했어요")));
        }

        @Test
        void 탈퇴한_회원_행에는_원래_아이디_닉네임_비밀번호가_남지_않는다() throws Exception {
            String loginId = newLoginId();
            MockHttpSession me = signUp(mvc, loginId, "흔적없음");
            Long memberId = member(loginId).getId();
            String hashBefore = passwordHashOf(memberId);

            mvc.perform(deleteWith(me, PASSWORD)).andExpect(status().is3xxRedirection());

            Member gone = members.findById(memberId).orElseThrow();
            // 형식으로 확인한다: "deleted-" + 영문 소문자·숫자 12자 = loginId 컬럼 길이(20).
            // 무작위 12자에는 회원 번호 숫자가 우연히 섞일 수 있어(한 자리 번호면 약 29%) "번호를 포함하지 않는다"는 가끔 실패했다(#157).
            // 형식을 지키면서 번호를 드러내는 실수(번호를 0으로 채운 12자리)는 따로 막는다. 무작위가 우연히 같을 확률은 1/36^12 다
            assertThat(gone.getLoginId()).matches("deleted-[a-z0-9]{12}")
                    .isNotEqualTo(String.format("deleted-%012d", memberId))
                    .isNotEqualTo(loginId);
            assertThat(gone.getNickname()).isEqualTo("탈퇴한 회원");
            assertThat(gone.getDeletedAt()).isNotNull();
            // 비밀번호: 해시가 바뀌었고, 원래 비밀번호로는 새 해시와 맞지 않는다(아래 로그인 확인은 비밀번호 비교 전에 걸러져 이걸 잡지 못한다)
            String hashAfter = passwordHashOf(memberId);
            assertThat(hashAfter).isNotEqualTo(hashBefore);
            assertThat(passwordEncoder.matches(PASSWORD, hashAfter)).isFalse();
            // 익명화한 아이디로도 로그인 처리가 회원을 찾지 않는다(비밀번호 비교 전에 거른다, 이중 방어)
            assertThatThrownBy(() -> userDetails.loadUserByUsername(gone.getLoginId()))
                    .isInstanceOf(UsernameNotFoundException.class);
        }

        /** member 행의 비밀번호 해시 컬럼을 그대로 읽는다. */
        private String passwordHashOf(Long memberId) {
            return jdbc.queryForObject("select password_hash from member where id = ?", String.class, memberId);
        }

        @Test
        void deleted로_시작하는_아이디로는_가입할_수_없다() throws Exception {
            // 지금 가입 규칙은 하이픈을 받지 않아 익명화 아이디와 겹칠 수 없다. 규칙이 바뀌어도 이 약속이 깨지면 알린다
            mvc.perform(signUpRequest("deleted-abcdef123456", "흉내쟁이")).andExpect(status().isBadRequest());
        }

        @Test
        void 탈퇴한_회원이라는_닉네임으로는_가입할_수_없다() throws Exception {
            // "탈퇴한 회원"은 탈퇴했다는 표시다. 살아 있는 회원이 쓰면 후원 내역에서 진짜 탈퇴자와 구분할 수 없다(띄어쓰기만 바꾼 것도 막는다)
            for (String nickname : new String[] {"탈퇴한 회원", " 탈퇴한회원 ", "탈퇴한  회원"}) {
                mvc.perform(signUpRequest(newLoginId(), nickname))
                        .andExpect(status().isBadRequest())
                        .andExpect(content().string(containsString("쓸 수 없는 닉네임")));
            }
        }

        @Test
        void 탈퇴한_회원의_지워진_방송에는_후원_주문을_만들_수_없다() throws Exception {
            MockHttpSession me = signUp(mvc, newLoginId(), "받던이");
            Long mine = recordedBy(me);
            MockHttpSession donor = signUp(mvc, newLoginId(), "늦은후원자");

            mvc.perform(deleteWith(me, PASSWORD)).andExpect(status().is3xxRedirection());

            // 방송 정리로 방송이 지워져 없는 방송이다
            mvc.perform(post("/donations").session(donor).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"kind\":\"RECORDED\",\"broadcastId\":" + mine + ",\"amount\":1000,\"message\":\"\"}"))
                    .andExpect(status().isNotFound());
            assertThat(donations.total(DonationKind.RECORDED, mine)).isZero();
        }

        @Test
        void 탈퇴한_회원이_받는_방송이_남아_있어도_후원_주문은_거절된다() throws Exception {
            String loginId = newLoginId();
            MockHttpSession me = signUp(mvc, loginId, "받던이2");
            Long memberId = member(loginId).getId();
            MockHttpSession donor = signUp(mvc, newLoginId(), "늦은후원자2");
            mvc.perform(deleteWith(me, PASSWORD)).andExpect(status().is3xxRedirection());
            // 방송 정리를 빠져나간 방송(예: 행 잠금이 없던 때(#127 이전)에 남은 것)을 흉내 낸다. 서비스는 탈퇴한 회원의 등록을 거절하므로,
            // 다른 회원이 등록한 방송의 소유자를 DB 에서 바꿔 만든다
            Long leftover = recordedBy(signUp(mvc, newLoginId(), "원래주인"));
            assertThat(jdbc.update("update recorded_broadcast set owner_id = ? where id = ?", memberId, leftover)).isOne();

            // 주문 생성이 수신자가 탈퇴했는지를 따로 확인해 거절한다(방어선 두 겹)
            mvc.perform(post("/donations").session(donor).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"kind\":\"RECORDED\",\"broadcastId\":" + leftover + ",\"amount\":1000,\"message\":\"\"}"))
                    .andExpect(status().isBadRequest());
            assertThat(donations.total(DonationKind.RECORDED, leftover)).isZero();
        }

        @Test
        void 탈퇴하면_내가_쓴_댓글이_지워지고_남의_댓글은_남는다() throws Exception {
            MockHttpSession me = signUp(mvc, newLoginId(), "댓글러");
            MockHttpSession other = signUp(mvc, newLoginId(), "다른이");
            Long recordedId = recordedBy(signUp(mvc, newLoginId(), "방송주인"));
            comment(me, recordedId, "내가 쓴 댓글");
            comment(other, recordedId, "남이 쓴 댓글");

            mvc.perform(deleteWith(me, PASSWORD)).andExpect(status().is3xxRedirection());

            assertThat(commentBodies(recordedId)).containsExactly("남이 쓴 댓글");
        }

        @Test
        void 내가_보낸_후원은_탈퇴한_회원으로_메시지_없이_남고_합계는_그대로다() throws Exception {
            MockHttpSession me = signUp(mvc, newLoginId(), "후원했던이");
            Long recordedId = recordedBy(signUp(mvc, newLoginId(), "받은이"));
            donate(me, recordedId, 5000, "힘내세요", "pk_keep");
            long before = donations.total(DonationKind.RECORDED, recordedId);

            mvc.perform(deleteWith(me, PASSWORD)).andExpect(status().is3xxRedirection());

            assertThat(donations.total(DonationKind.RECORDED, recordedId)).isEqualTo(before).isEqualTo(5000);
            assertThat(donations.list(DonationKind.RECORDED, recordedId)).singleElement().satisfies(d -> {
                assertThat(d.donorNickname()).isEqualTo("탈퇴한 회원");
                assertThat(d.message()).isNull();
                assertThat(d.amount()).isEqualTo(5000);
            });
        }

        @Test
        void 승인_전_후원_주문은_보낸_것도_받을_것도_닫혀_이후_통지가_와도_확정되지_않는다() throws Exception {
            MockHttpSession me = signUp(mvc, newLoginId(), "대기주문");
            MockHttpSession other = signUp(mvc, newLoginId(), "상대");
            Long othersRecorded = recordedBy(other);
            Long myRecorded = recordedBy(me);
            String sent = order(me, othersRecorded, 3000, "보낼 후원");
            String toMe = order(other, myRecorded, 2000, "받을 후원");

            mvc.perform(deleteWith(me, PASSWORD)).andExpect(status().is3xxRedirection());

            // 내가 보낸 주문: 결제사 웹훅이 와도 확정되지 않는다(결제사에 묻기 전에 거절)
            gateway.onQuery = key -> new PaymentResult("DONE", 3000, sent, key);
            mvc.perform(post("/donations/webhook").contentType(MediaType.APPLICATION_JSON)
                            .content("{\"eventType\":\"PAYMENT_STATUS_CHANGED\",\"data\":{\"paymentKey\":\"pk_sent\",\"orderId\":\""
                                    + sent + "\",\"status\":\"DONE\"}}"))
                    .andExpect(status().isOk());
            assertThat(donations.total(DonationKind.RECORDED, othersRecorded)).isZero();
            // 나에게 올 주문: 상대가 결제창에서 돌아와도 승인 API 를 부르지 않는다(돈이 빠져나가지 않는다)
            mvc.perform(successRedirect(other, toMe, 2000, "pk_tome"));
            assertThat(gateway.confirms).isEmpty();
            assertThat(gateway.queries).isEmpty();
        }

        @Test
        void 승인_직후_주문이_탈퇴로_닫혀_있으면_리다이렉트가_이_주문의_결제를_취소한다() throws Exception {
            String loginId = newLoginId();
            MockHttpSession me = signUp(mvc, loginId, "겹친탈퇴");
            Long recordedId = recordedBy(signUp(mvc, newLoginId(), "받는이"));
            String orderId = order(me, recordedId, 4000, "");
            Long memberId = member(loginId).getId();
            // 결제사가 승인한 바로 그때 다른 기기에서 탈퇴가 끝난 상황(스펙 가정 8)
            gateway.onConfirm = c -> {
                accountDeletion.execute(memberId);
                return new PaymentResult("DONE", c.amount(), c.orderId(), c.paymentKey());
            };

            mvc.perform(successRedirect(me, orderId, 4000, "pk_race"));

            assertThat(gateway.cancels).extracting(FakePaymentGateway.Cancel::paymentKey).containsExactly("pk_race");
            assertThat(donations.total(DonationKind.RECORDED, recordedId)).isZero();
        }

        @Test
        void 정리_중_하나라도_실패하면_아무것도_바뀌지_않는다() throws Exception {
            String loginId = newLoginId();
            MockHttpSession me = signUp(mvc, loginId, "롤백될이");
            Long recordedId = recordedBy(signUp(mvc, newLoginId(), "받는이"));
            comment(me, recordedId, "지워지면 안 되는 댓글");
            donate(me, recordedId, 1000, "남아야 할 메시지", "pk_rollback");
            String pending = order(me, recordedId, 2000, "");
            FailingListener.failFor = member(loginId).getId();

            // MockMvc 는 처리되지 않은 예외를 오류 화면(500)으로 바꾸지 않고 그대로 던진다(실제 서버에서는 500 오류 화면)
            assertThatThrownBy(() -> mvc.perform(deleteWith(me, PASSWORD))).hasRootCauseMessage("테스트용 실패");

            assertThat(member(loginId).getNickname()).isEqualTo("롤백될이");
            assertThat(member(loginId).getDeletedAt()).isNull();
            assertThat(commentBodies(recordedId)).contains("지워지면 안 되는 댓글");
            assertThat(donations.list(DonationKind.RECORDED, recordedId)).singleElement()
                    .satisfies(d -> assertThat(d.message()).isEqualTo("남아야 할 메시지"));
            // 대기 주문도 닫히지 않았다: 결제창에서 돌아오면 그대로 확정된다
            mvc.perform(successRedirect(me, pending, 2000, "pk_after_rollback")).andExpect(status().isOk());
            assertThat(donations.total(DonationKind.RECORDED, recordedId)).isEqualTo(3000);
        }
    
        @Test
        void 탈퇴하면_내_녹화방송과_영상_파일과_라이브_방송이_지워진다() throws Exception {
            MockHttpSession me = signUp(mvc, newLoginId(), "방송하던이");
            Long uploaded = uploadedBy(me);
            Long linked = recordedBy(me);
            Path video = videoFileOf(uploaded);
            assertThat(video).exists();
            // 이미 끝난 라이브와 방송 중인 라이브를 하나씩 둔다(한 회원은 방송 중인 라이브를 하나만 가질 수 있다)
            Long ended = liveBy(me);
            mvc.perform(post("/live/" + ended + "/end").session(me)).andExpect(status().isOk());
            Long onAir = liveBy(me);
            Long othersLive = liveBy(signUp(mvc, newLoginId(), "다른방송자"));

            mvc.perform(deleteWith(me, PASSWORD)).andExpect(status().is3xxRedirection());

            assertThat(recordedExists(uploaded)).isFalse();
            assertThat(recordedExists(linked)).isFalse();
            assertThat(video).doesNotExist();
            assertThat(lives.find(ended)).isEmpty();
            assertThat(lives.find(onAir)).isEmpty();
            // 다른 회원의 방송은 그대로다
            assertThat(lives.find(othersLive)).isPresent();
        }

        @Test
        void 내_방송에_남이_쓴_댓글도_함께_지워진다() throws Exception {
            MockHttpSession me = signUp(mvc, newLoginId(), "방송주인탈퇴");
            Long mine = recordedBy(me);
            comment(signUp(mvc, newLoginId(), "시청자"), mine, "남이 내 방송에 쓴 댓글");

            mvc.perform(deleteWith(me, PASSWORD)).andExpect(status().is3xxRedirection());

            // 방송이 없어지면 댓글 목록도 비어 있다(방송 삭제 이벤트로 지워짐)
            assertThat(commentBodies(mine)).isEmpty();
        }

        @Test
        void 탈퇴가_되돌려지면_영상_파일과_방송이_남아_있다() throws Exception {
            String loginId = newLoginId();
            MockHttpSession me = signUp(mvc, loginId, "파일지킴");
            Long uploaded = uploadedBy(me);
            Path video = videoFileOf(uploaded);
            Long onAir = liveBy(me);
            FailingListener.failFor = member(loginId).getId();

            assertThatThrownBy(() -> mvc.perform(deleteWith(me, PASSWORD))).hasRootCauseMessage("테스트용 실패");

            // 파일 삭제는 커밋 뒤에 한다: 롤백되면 DB 의 방송도, 디스크의 파일도 그대로다
            assertThat(recordedExists(uploaded)).isTrue();
            assertThat(video).exists();
            assertThat(lives.find(onAir)).hasValueSatisfying(live -> assertThat(live.isOnAir()).isTrue());
        }

        @Test
        @ExtendWith(OutputCaptureExtension.class)
        void 커밋_뒤_영상_파일_삭제가_실패해도_탈퇴는_정상으로_끝나고_남은_파일_이름이_로그에_남는다(CapturedOutput output)
                throws Exception {
            String loginId = newLoginId();
            MockHttpSession me = signUp(mvc, loginId, "파일못지움");
            Long uploaded = uploadedBy(me);
            Path video = videoFileOf(uploaded);
            Long onAir = liveBy(me);
            FailingVideoStorage.failDeletes = true;

            // 파일 삭제 실패는 이미 커밋된 탈퇴를 500 으로 바꾸지 않는다(로그만 남긴다)
            mvc.perform(deleteWith(me, PASSWORD)).andExpect(redirectedUrl("/broadcasts?deleted"));

            assertThat(recordedExists(uploaded)).isFalse();
            assertThat(lives.find(onAir)).isEmpty();
            // 파일만 찌꺼기로 남는다(보이지 않으니 덜 나쁜 쪽)
            assertThat(video).exists();
            // 스프링도 예외를 잡아 로그를 남기지만 파일 이름은 없다: 운영자가 남은 파일을 찾을 수 있게 보관 이름이 로그에 있어야 한다
            assertThat(output.getOut()).contains("영상 파일을 삭제하지 못해", video.getFileName().toString());
        }

        /** 같은 회원으로 따로 로그인한 두 번째 세션(다른 기기). */
        MockHttpSession logIn(String loginId) throws Exception {
            return (MockHttpSession) mvc.perform(post("/login").param("username", loginId).param("password", PASSWORD))
                    .andExpect(redirectedUrl("/"))
                    .andReturn().getRequest().getSession(false);
        }

        @Test
        void 한_기기에서_탈퇴하면_다른_기기의_세션은_다음_요청에서_로그인_화면으로_가고_댓글을_쓸_수_없다() throws Exception {
            String loginId = newLoginId();
            MockHttpSession phone = signUp(mvc, loginId, "두기기");
            MockHttpSession laptop = logIn(loginId);
            Long recordedId = recordedBy(signUp(mvc, newLoginId(), "방송주인"));

            mvc.perform(deleteWith(phone, PASSWORD)).andExpect(status().is3xxRedirection());

            // 공개 화면이라도 끊긴 세션은 로그인 화면으로 보내 "로그아웃됐다"는 걸 알게 한다
            // (CSRF 쿠키도 지워, 그 기기에서 되살아난 옛 화면도 가려진다. #187)
            mvc.perform(get("/broadcasts").session(laptop)).andExpect(redirectedUrl("/login"))
                    .andExpect(cookie().maxAge("XSRF-TOKEN", 0));
            // 세션이 끝났으니 다음 요청부터는 비로그인이다: 댓글 쓰기는 로그인 화면으로 가고 댓글이 생기지 않는다
            mvc.perform(post("/broadcasts/" + recordedId + "/comments").session(laptop).param("body", "남으면 안 되는 댓글"))
                    .andExpect(redirectedUrl("/login"));
            assertThat(commentBodies(recordedId)).doesNotContain("남으면 안 되는 댓글");
        }

        @Test
        void 끊긴_세션의_JSON_요청과_WebSocket_연결은_401이다() throws Exception {
            String loginId = newLoginId();
            MockHttpSession phone = signUp(mvc, loginId, "앱사용자");
            MockHttpSession app = logIn(loginId);
            MockHttpSession socket = logIn(loginId);

            mvc.perform(deleteWith(phone, PASSWORD)).andExpect(status().is3xxRedirection());

            // fetch 는 리다이렉트를 따라가 로그인 화면 HTML 을 받으면 오류를 알 수 없다: 상태 코드로 알린다
            mvc.perform(get("/broadcasts/1/comments").session(app).accept(MediaType.APPLICATION_JSON))
                    .andExpect(status().isUnauthorized());
            // 탈퇴한 회원의 세션으로 새 방송자 연결(WebSocket 핸드셰이크)을 열 수 없다
            mvc.perform(get("/ws/live/1/broadcaster").session(socket)).andExpect(status().isUnauthorized());
        }

        @Test
        void 앱의_fetch_모양_그대로_보낸_요청도_401이고_화면_이동만_로그인_화면으로_간다() throws Exception {
            String loginId = newLoginId();
            MockHttpSession phone = signUp(mvc, loginId, "fetch사용자");
            MockHttpSession start = logIn(loginId);
            MockHttpSession end = logIn(loginId);
            MockHttpSession page = logIn(loginId);

            mvc.perform(deleteWith(phone, PASSWORD)).andExpect(status().is3xxRedirection());

            // live/new.html 의 방송 시작 fetch 와 같은 모양: Content-Type 만 JSON 이고 Accept 는 없다
            mvc.perform(post("/live").session(start).contentType(MediaType.APPLICATION_JSON).content("{\"title\":\"t\"}"))
                    .andExpect(status().isUnauthorized());
            // live/watch.html 의 방송 종료 fetch 처럼 헤더가 거의 없는 요청: 브라우저가 붙이는 Sec-Fetch-Mode 로 fetch 임을 안다
            mvc.perform(post("/live/1/end").session(end).header("Sec-Fetch-Mode", "cors"))
                    .andExpect(status().isUnauthorized());
            // 주소창·링크로 연 화면 이동(navigate)은 로그인 화면으로 보낸다
            mvc.perform(get("/broadcasts").session(page).header("Sec-Fetch-Mode", "navigate"))
                    .andExpect(redirectedUrl("/login"));
        }

        @Test
        void 탈퇴하지_않은_회원의_다른_세션은_그대로다() throws Exception {
            String loginId = newLoginId();
            MockHttpSession phone = signUp(mvc, loginId, "남는이");
            MockHttpSession laptop = logIn(loginId);

            mvc.perform(deleteWith(phone, "wrong-password")).andExpect(status().isBadRequest());

            mvc.perform(get("/account").session(laptop)).andExpect(status().isOk());
            mvc.perform(get("/broadcasts").session(laptop))
                    .andExpect(status().isOk())
                    .andExpect(content().string(containsString("남는이")));
        }
    }
}
