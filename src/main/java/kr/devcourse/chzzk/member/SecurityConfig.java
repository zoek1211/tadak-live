package kr.devcourse.chzzk.member;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Duration;
import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.ObjectPostProcessor;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.rememberme.RememberMeAuthenticationFilter;
import org.springframework.security.web.authentication.session.ChangeSessionIdAuthenticationStrategy;
import org.springframework.security.web.context.DelegatingSecurityContextRepository;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.RequestAttributeSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextHolderFilter;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

/**
 * 세션 폼 로그인과 CSRF. 로그인이 필요한 화면(라이브 송출 화면, 녹화방송 등록·수정·삭제, 댓글 작성·수정·삭제, 내 정보·회원 탈퇴)은
 * 비로그인 요청을 /login으로 보내고, 나머지는 공개다. 소유자·작성자 여부는 각 서비스가 검사한다(JSON·fetch 경로는
 * 컨트롤러가 401로 거절). CSRF는 모든 변경 요청에 켠다. CSRF 토큰은 쿠키(XSRF-TOKEN)에 두고 폼은 _csrf 필드, fetch는 X-XSRF-TOKEN 헤더로 보낸다.
 * WebSocket 시그널링 경로(/ws/**)는 CSRF 대상에서 뺀다. 탈퇴했거나 이용이 정지된 회원의 남은 세션은 DeletedMemberFilter 가 요청마다 끊는다.
 * 세션이 없어도 로그인 유지 쿠키(remember-me)가 있으면 그 요청에서 로그인을 되살려 세션에 저장한다(ADR 0006). 앱이 쿠키를 실어 부르는 API(APP_CALLS)만 저장하지 않는다.
 * 클라이언트용 공개 읽기 API(/api/**)만 다른 출처의 GET을 허용한다(CORS, 모든 출처, 쿠키 없음). 화면 경로는 CORS를 열지 않는다.
 */
@Configuration
class SecurityConfig {

    /**
     * 앱의 Rust 쪽이 웹뷰 쿠키를 실어 부르는 API(로그인 여부 #170, 내 다시 보기인지 확인·수정·삭제 #202, 다시 보기의 댓글·신고·차단).
     * 부르는 앱이 응답의 쿠키를 버리므로, 이 경로들에서만 세션을 만들지도 바꾸지도 끝내지도 않는다.
     */
    static final RequestMatcher APP_CALLS = new OrRequestMatcher(
            PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.GET, "/api/login-status"),
            PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.GET, "/api/broadcasts/{id}/ownership"),
            PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.PATCH, "/api/broadcasts/{id}"),
            PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.DELETE, "/api/broadcasts/{id}"),
            PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.GET, "/api/broadcasts/{id}/comments"),
            PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.POST, "/api/broadcasts/{id}/comments"),
            PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.PATCH, "/api/comments/{id}"),
            PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.DELETE, "/api/comments/{id}"),
            PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.POST, "/api/reports"),
            PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.POST, "/api/blocks"));

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    /**
     * CSRF 토큰을 두는 곳(쿠키 XSRF-TOKEN). 로그인 필터 밖에서 로그인을 시작하거나 끝내는 코드도 토큰을 바꿀 수 있게
     * 빈으로 둔다(CsrfTokenRotation).
     */
    @Bean
    CsrfTokenRepository csrfTokenRepository() {
        return CookieCsrfTokenRepository.withHttpOnlyFalse();
    }

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, MemberRepository members, CsrfTokenRepository csrfTokens, CsrfTokenRotation csrfRotation,
                                            MemberRememberMeServices rememberMe, RememberedLoginService rememberedLogins) throws Exception {
        http
                // 세션에서 로그인 정보를 읽은 바로 뒤에서 탈퇴한 회원의 남은 세션을 끊는다(SPEC-account-deletion.md 가정 4)
                // 탈퇴 기능 설정(chzzk.account.deletion-enabled)과 관계없이 항상 건다: 켰다가 다시 끄면 이미 탈퇴한 회원이 DB 에 있는데,
                // 그때 필터까지 꺼지면 그 회원의 남은 세션이 되살아난다. 대가는 로그인된 요청마다 기본 키 exists 조회 한 번
                .addFilterAfter(new DeletedMemberFilter(members, csrfRotation), SecurityContextHolderFilter.class)
                // 로그인 유지 토큰으로 되살린 세션은 그 토큰이 지워지거나 만료되면 함께 끝낸다(ADR 0006)
                // CSRF 검사 뒤, 로그인 유지 필터 앞: 여기서 토큰을 바꾸므로 검사보다 먼저면 옳은 요청이 403 이 되고,
                // 되살리기보다 뒤면 함께 온 유효한 새 쿠키로 되살아나지 못한다
                .addFilterAfter(new RememberedSessionFilter(rememberedLogins, csrfRotation), CsrfFilter.class)
                .cors(cors -> cors.configurationSource(apiCors()))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/live/new").authenticated()
                        // 내 정보·회원 탈퇴: 로그인 필수(SPEC-account-deletion.md 가정 5)
                        .requestMatchers("/account", "/account/**").authenticated()
                        // 녹화방송 관리: 로그인 필수(소유자 여부는 컨트롤러가 검사해 403)
                        .requestMatchers("/broadcasts/new", "/broadcasts/*/edit", "/broadcasts/*/delete").authenticated()
                        .requestMatchers(HttpMethod.POST, "/broadcasts").authenticated()
                        // 결제창이 후원자의 브라우저로 돌려보내는 화면: 로그인 필수(후원자 본인 여부는 서비스가 검사해 403)
                        .requestMatchers("/donations/success", "/donations/fail").authenticated()
                        .requestMatchers(HttpMethod.POST, "/broadcasts/*/comments", "/live/*/comments",
                                "/comments/*/edit", "/comments/*/delete").authenticated()
                        // 신고: 로그인한 회원만(SPEC-ugc-moderation.md 가정 1). 비로그인이면 로그인 화면으로
                        .requestMatchers("/reports", "/reports/**").authenticated()
                        // 차단·해제도 로그인한 회원만(SPEC-ugc-moderation.md 가정 3)
                        .requestMatchers("/blocks", "/blocks/**").authenticated()
                        // 운영자 화면: 로그인 필수. 운영자인지는 컨트롤러가 검사해 403(SPEC-ugc-moderation.md 가정 6)
                        // 되살린 로그인(remember-me)으로는 들어갈 수 없다: 남의 글을 지우고 회원을 탈퇴시키는 곳이라,
                        // 오래가는 쿠키가 새어도 쓸 수 없게 비밀번호로 로그인한 세션만 받는다(ADR 0006)
                        .requestMatchers("/admin/**").fullyAuthenticated()
                        .anyRequest().permitAll())
                .csrf(csrf -> csrf
                        .csrfTokenRepository(csrfTokens)
                        .csrfTokenRequestHandler(new CsrfTokenRequestAttributeHandler())
                        .ignoringRequestMatchers("/ws/**", "/donations/webhook"))
                .formLogin(form -> form
                        .loginPage("/login")
                        .defaultSuccessUrl("/")
                        .failureUrl("/login?error")
                        .permitAll())
                // 로그아웃 때 토큰을 지우는 일도 이 설정이 연결한다(MemberRememberMeServices 는 LogoutHandler 이기도 하다)
                .rememberMe(remember -> remember
                        .rememberMeServices(rememberMe)
                        .key(rememberMe.getKey())
                        .addObjectPostProcessor(restoreQuietly()))
                .logout(logout -> logout
                        .logoutUrl("/logout")
                        .logoutSuccessUrl("/")
                        .permitAll());
        return http.build();
    }

    /**
     * 로그인을 되살릴 때는 세션 번호만 바꾸고(세션 고정 방지) CSRF 토큰은 그대로 둔다.
     * 기본 동작은 새 로그인처럼 토큰도 바꾸는데, 그러면 세션이 끝난 사이 열어 둔 화면이 들고 있던 토큰으로 보낸
     * 두 번째 요청이나, 앱을 켠 직후 겹친 요청이 받은 화면의 요청이 403 이 된다. 같은 회원으로 이어지는 것이라 바꿀 이유가 없다.
     *
     * <p>앱이 쿠키를 실어 부르는 API(APP_CALLS)에서는 이 요청 안에서만 되살리고 세션을 만들지도 바꾸지도 않는다. 그 API 를 부르는 앱은
     * 응답의 세션 쿠키를 버리므로(#170), 저장하면 물을 때마다 아무도 못 쓰는 세션이 쌓이고, 있던 세션의 번호를 바꾸면 웹뷰가 그 세션을 잃는다.
     * 토큰 확인은 다른 요청과 똑같이 한다.
     */
    private static ObjectPostProcessor<RememberMeAuthenticationFilter> restoreQuietly() {
        return new ObjectPostProcessor<>() {
            @Override
            public <O extends RememberMeAuthenticationFilter> O postProcess(O filter) {
                var changeSessionId = new ChangeSessionIdAuthenticationStrategy();
                filter.setSessionAuthenticationStrategy((authentication, request, response) -> {
                    if (!APP_CALLS.matches(request)) {
                        changeSessionId.onAuthentication(authentication, request, response);
                    }
                });
                // 세션에 저장하는 일만 건너뛴다. 로그인 정보는 필터가 이미 이 요청의 컨텍스트에 넣었다
                var session = new HttpSessionSecurityContextRepository() {
                    @Override
                    public void saveContext(SecurityContext context, HttpServletRequest request, HttpServletResponse response) {
                        if (!APP_CALLS.matches(request)) {
                            super.saveContext(context, request, response);
                        }
                    }
                };
                // 요청 속성에도 저장하는 것까지 Spring Security 의 기본 구성과 같다
                filter.setSecurityContextRepository(new DelegatingSecurityContextRepository(
                        new RequestAttributeSecurityContextRepository(), session));
                return filter;
            }
        };
    }

    /** /api/** 에만 적용: 데스크톱 앱 웹뷰(tauri://localhost 등) 같은 다른 출처의 GET. 자격 증명(쿠키)은 허용하지 않는다. */
    private static CorsConfigurationSource apiCors() {
        CorsConfiguration api = new CorsConfiguration();
        api.setAllowedOrigins(List.of(CorsConfiguration.ALL));
        api.setAllowedMethods(List.of(HttpMethod.GET.name()));
        api.setAllowCredentials(false);
        api.setMaxAge(Duration.ofHours(1));
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/**", api);
        return source;
    }
}
