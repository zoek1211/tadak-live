package kr.devcourse.chzzk.appclient;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 웹 화면을 연 타닥 라이브 앱(SPEC-mobile-app.md 가정 9, SPEC-desktop-app.md 가정 5). 앱 웹뷰는 User-Agent 끝에
 * `TadakLiveApp (ios)` 같은 표시를 붙인다. 같은 창 이동 전에 설치한 옛 데스크톱 앱은 표시가 없어 브라우저로 본다(웹 화면을 새 창으로 연다).
 * User-Agent 는 누구나 바꿀 수 있으므로 **화면 표시(후원 영역·"앱 받기"·"앱 목록으로" 막대)와 로그인 유지의 기본값(ADR 0006)에만**
 * 쓰고 권한 판단에는 쓰지 않는다. 로그인 유지는 속여도 자기 로그인이 오래갈 뿐이라(웹에서 체크박스를 고른 것과 같다) 괜찮다.
 */
public enum AppClient {
    IOS("tauri://localhost/", false),
    /** 시스템 뒤로 가기 버튼이 웹뷰 기록을 되돌리므로 막대가 필요 없다(SPEC-mobile-app.md 가정 6). */
    ANDROID(null, false),
    MACOS("tauri://localhost/", true),
    /** WebView2 는 사용자 스킴을 쓰지 못해, Tauri 가 앱 로컬 화면을 http 주소로 연다(설정 useHttpsScheme 의 기본값 false). */
    WINDOWS("http://tauri.localhost/", true);

    /** 스펙 가정 9의 형식 그대로(대소문자 구분). 앱(desktop/src-tauri/src/user_agent.rs)이 붙이는 문자열과 같아야 한다. */
    private static final Pattern MARKER = Pattern.compile("TadakLiveApp \\((ios|android|macos|windows)\\)");

    private final String homeUrl;
    private final boolean desktop;

    AppClient(String homeUrl, boolean desktop) {
        this.homeUrl = homeUrl;
        this.desktop = desktop;
    }

    /** User-Agent 에서 앱 표시를 찾는다. 없거나(보통 브라우저, 옛 데스크톱 앱) 형식이 다르면 null. */
    public static AppClient fromUserAgent(String userAgent) {
        if (userAgent == null) {
            return null;
        }
        Matcher matcher = MARKER.matcher(userAgent);
        if (!matcher.find()) {
            return null;
        }
        return switch (matcher.group(1)) {
            case "ios" -> IOS;
            case "android" -> ANDROID;
            case "macos" -> MACOS;
            case "windows" -> WINDOWS;
            default -> throw new IllegalStateException("MARKER 에만 있고 여기 없는 플랫폼: " + matcher.group(1));
        };
    }

    /**
     * 어느 플랫폼이든 타닥 라이브 앱인가. {@link #fromUserAgent}와 달리 표시의 앞부분만 본다:
     * 새 플랫폼의 앱이 먼저 배포돼도 로그인 유지(ADR 0006)가 앱으로 알아보게 한다.
     */
    public static boolean isApp(String userAgent) {
        return userAgent != null && userAgent.contains("TadakLiveApp (");
    }

    /** "앱 목록으로" 막대와 로고가 돌아갈 앱 로컬 화면의 주소. 막대를 그리지 않는 앱(Android)이면 null. */
    public String getHomeUrl() {
        return homeUrl;
    }

    /**
     * 데스크톱 앱인가. 데스크톱에서는 막대에 "브라우저로 열기"를 두고, 후원 영역을 숨기지 않는 대신
     * 결제 버튼이 그 방송을 브라우저로 연다(앱의 이동 규칙이 토스 결제창을 막는다).
     */
    public boolean isDesktop() {
        return desktop;
    }
}
