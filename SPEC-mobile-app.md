# Spec: mobile-app — V1

Status: implemented(2026-12-13, iOS: 완료 기준 실기기 확인 [#59](https://github.com/zoek1211/tadak-live/issues/59). Android 열은 Android 대상 생성 [#99](https://github.com/zoek1211/tadak-live/issues/99) 뒤로 보류. 완료 기준 10(WebRTC 시청)은 방송 기기와 **같은 Wi-Fi** 에서만 확인했고, 셀룰러(다른 NAT)는 TURN 없음 위험으로 [#113](https://github.com/zoek1211/tadak-live/issues/113)에서 확인) · 승인 2026-12-11 · 모듈 지도: `CAPABILITY-MAP-mobile.md`(2026-12-11 승인) · 의도: `docs/intent/mobile-release.md` · 바탕: `SPEC-desktop-app.md`(implemented) · 쓰는 API: `SPEC-broadcast-api.md`(implemented)

## Objective

`desktop/`의 Tauri 2 앱을 **iOS·Android에서도 돌아가게** 넓힌다. 목록은 데스크톱과 같은 코드를 쓰고, 웹 화면(라이브 시청·로그인·회원가입·댓글, 2027-01-01부터 다시 보기도: 결정 8)은 모바일에서 **한 창 안에서 이동**하는 방식으로 바꾼다. 이 모듈의 결과물은 **시뮬레이터·에뮬레이터와 실기기에서 실행되는 디버그·릴리스 빌드**까지다. 서명, 스토어 등록, 배포는 `ios-release`와 `android-apk`가 맡는다.

사용자:
- **시청자(iPhone·Android 폰):** 앱을 열면 방송 목록이 보이고, 녹화방송을 바로 재생하고, 라이브는 눌러서 본다. 로그인하면 댓글을 쓸 수 있다.
- **심사자(Apple):** 테스트 계정으로 로그인해 목록·시청·댓글을 확인하고, 웹 화면에서 신고·차단·탈퇴로 갈 수 있다(그 기능 자체는 서버 모듈들이 만든다).
- **기존 데스크톱 사용자:** 아무것도 달라지지 않는다. (2026-12-31 #117 에서 데스크톱도 이 문서의 같은 창 방식을 쓰게 됐다: `SPEC-desktop-app.md` 가정 5. 아래에서 "데스크톱은 새 창"이라는 설명은 그 전의 기록이다.)

## 가정

1. **같은 코드베이스, 같은 폴더.** `desktop/`에 모바일 대상을 더한다(지도 공통 결정 1). `pnpm tauri android init`·`pnpm tauri ios init`이 만드는 `src-tauri/gen/android`·`src-tauri/gen/apple`은 **커밋한다.** Tauri가 권장하는 방식이고, 권한 문구·아이콘 같은 네이티브 설정이 이 안에 들어가기 때문이다.
2. **모바일 설정은 플랫폼별 파일로 덮어쓴다.** `tauri.conf.json`은 그대로 두고 `tauri.ios.conf.json`·`tauri.android.conf.json`에 모바일 값만 적는다. Tauri가 빌드 대상에 맞춰 이 파일을 기본 설정 위에 합친다.
3. **모바일 식별자는 `im.zoek.tadaklive`.** 소유한 도메인 `zoek.im`을 거꾸로 쓴 형태다. 처음 정한 `im.zoek.tadak`은 개발 빌드를 무료 개인 팀으로 서명할 때 Xcode 자동 서명이 그 팀에 등록해 버려, 유료 팀에서 App ID로 쓸 수 없었다(2026-12-18, #86). 무료 개인 팀의 등록은 지울 화면이 없어 새 값으로 바꿨다. 데스크톱 식별자 `live.tadak.desktop`은 바꾸지 않는다(지도 공통 결정 2). **스토어에 한 번 올리면 바꿀 수 없다.** 2026-12-11 확정.
4. **웹 화면은 같은 창 안에서 이동한다.** 모바일에는 `WebviewWindow`(새 창)가 없다. 그래서 `web.ts`가 플랫폼을 보고, 모바일이면 앱의 메인 웹뷰를 웹 주소로 이동시킨다. 데스크톱은 처음에 새 창을 그대로 뒀다가 2026-12-31(#117) 같은 방식으로 바꿨다. 로그인 쿠키는 메인 웹뷰 하나에 남으니, 한 번 로그인하면 이후 시청·댓글 화면도 로그인된 상태다.
5. **원격 웹 화면에는 앱 권한이 없다.** 메인 웹뷰가 `https://tadak.zoek.im`으로 이동해도 capabilities에 원격 출처(`remote`)를 넣지 않으므로 그 페이지는 Tauri 명령을 부를 수 없다. 데스크톱의 보안 결정과 같다. 앱 첫 화면이 머리글의 로그인 상태를 알려고 부르는 `check_login`(#170, 방법은 `SPEC-desktop-app.md` Decisions 4)와 플레이어가 내 다시 보기를 지울 때 부르는 `owns_recorded`·`delete_recorded`(#202)도 앱 로컬 화면만 부를 수 있다(뒤의 둘은 결정 8부터 데스크톱 플레이어만 부른다). iOS에서는 Tauri의 `cookies_for_url`을 쓰지 않는다: 이벤트 루프가 중첩돼 앱이 종료되므로 `WKHTTPCookieStore.getAllCookies`를 직접 부른다. Android는 아직 지원하지 않아 늘 "로그인"·"회원가입"을 보이고 앱 안 삭제 버튼이 없다(#99).
6. **앱으로 돌아오는 길은 두 가지.** Android는 시스템 뒤로 가기 버튼이 웹뷰 기록을 되돌린다. iOS는 시스템 뒤로 가기가 없으므로, 앱에서 연 웹 화면 위에 서버가 **"앱 목록으로" 막대**를 보여 준다(아래 9번의 앱 표시를 보고). 막대는 앱의 로컬 주소로 돌아간다. **[탐색(#55, 2026-12-12)](https://github.com/zoek1211/tadak-live/issues/55#issuecomment-7649628611)에서 확인:** iOS 시뮬레이터의 `tauri://localhost` 빌드에서 `https://tadak.zoek.im` 페이지에서 `tauri://localhost/`로 바로 이동해 앱 첫 화면이 다시 그려진다. `location.href` 대입과, 서버 막대와 같은 **`<a href="tauri://localhost/">` 링크 클릭**(스크립트의 `click()`) 둘 다 확인했다. `history.back()`은 필요 없다. 사람이 손가락으로 누르는 경우는 2026-12-13 iPhone 실기기에서 서버 막대로 확인했다(#58).
   **막다른 화면을 만들지 않는다.** 막대는 서버 템플릿이 그리므로, 우리 템플릿이 아닌 화면에서는 돌아갈 길이 없어진다. 그래서 책임을 이렇게 나눈다.
   - **서버:** 404·500 오류 화면도 같은 레이아웃의 `error.html` 템플릿으로 그려 막대를 보여 준다. 지금은 `templates/error*`·`server.error` 설정이 없어 Spring 기본 오류 페이지라 막대가 없다(2026-12-11 확인).
   - **앱:** 메인 웹뷰가 허용 출처가 아닌 주소로 이동하려 하면 막는다(Rust 쪽 탐색 가로채기). **사용자가 누른** 앱 밖 링크(다른 출처 `http(s)` 링크, `mailto:`)만 기본 브라우저(메일 앱)로 연다: 앱 초기화 스크립트가 클릭을 `tadak-external:` 이동으로 감싸고(아래 `target="_blank"` 항목), 감싸지 않은 다른 출처 이동(iframe·스크립트·리다이렉트)은 막기만 한다. iOS는 iframe 이동도 같은 가로채기를 거쳐 사용자 클릭과 구분할 수 없으므로, 그대로 브라우저로 넘기면 페이지를 여는 것만으로 누르지 않은 Safari가 뜬다(#111 리뷰). **허용 출처:** 서버 주소(`VITE_TADAK_API_BASE`의 출처, 기본 `https://tadak.zoek.im`)와 **앱 로컬 출처**(iOS `tauri://localhost`, Android `http://tauri.localhost`, 개발 중 `http://localhost:1420`). `http://localhost:1420`은 **디버그 빌드에서만** 허용하고 릴리스 빌드에는 넣지 않는다(Rust `cfg(debug_assertions)`). 앱 로컬 출처가 빠지면 "앱 목록으로" 막대가 막힌다. 기본 브라우저로 넘기는 주소는 **`http`·`https`와 `mailto:`만** 허용하고(`mailto:`는 약관·지원 화면의 연락 이메일), 그 밖의 스킴(`file:`·`tel:`·`intent:` 등)은 열지 않고 버린다.
   - **앱:** 웹 화면으로 이동하기 전에 서버에 닿는지 확인하고, 닿지 않으면 이동하지 않고 앱 화면에서 안내한다. 탐색 결과, 닿지 않는 주소로의 이동은 조용히 실패하고 **원래 페이지에 머문다**(오류 화면으로 바뀌지 않음). 갇히지는 않지만 눌러도 반응이 없으므로 이동 전 확인이 필요하다.
   - **앱:** `target="_blank"` 링크와 `window.open`은 이동 가로채기를 거치지 않고 새 창 요청으로 가며, 처리기가 없으면 **아무 일도 일어나지 않는다**(탐색 확인). **#56에서 확인:** 처음 계획한 `WebviewWindowBuilder::on_new_window`는 **iOS·Android에서 동작하지 않는다.** Tauri 2.12.7 문서 주석이 "Android / iOS: Not supported"이고, wry 0.57.3의 새 창 요청 처리(`createWebViewWithConfiguration`)는 macOS에서만 컴파일된다. 그래서 **앱 초기화 스크립트**(`src-tauri/src/external_links.js`, `initialization_script`)가 모든 페이지에서 `target="_blank"` 링크 클릭과 `window.open`을 가로채 `tadak-external:<encodeURIComponent(주소)>` 이동으로 바꾸고, Rust 이동 규칙(`nav_policy.rs`)이 이 이동을 취소한 뒤 안의 주소를 기본 브라우저로 연다. 원격 페이지에 Tauri 권한(IPC)을 주지 않는 방법이라 가정 5를 지킨다. 안의 주소는 원격 페이지가 고른 값이므로 **앞 항목의 탐색 가로채기와 같은 스킴 규칙**(`http`·`https`·`mailto:`만 열고 나머지는 버림)을 쓴다. 우리 서버 주소라도 새 창 요청이면 브라우저로 연다: 같은 창 이동으로 돌리면 `member/signup.html`의 이용약관 링크에서 입력하던 회원가입 값이 사라진다. **iOS 이동 가로채기는 iframe 안의 이동도 거친다**(wry가 메인 프레임을 구분하지 않음). 그래서 `about:`·`blob:`은 막지 않는다. 후원 결제창(토스) 같은 다른 출처 iframe은 (Safari를 띄우지 않고) 막히고, 앱에서는 후원 영역을 숨긴다(#58). 초기화 스크립트와 Rust 규칙의 감싸는 형식은 `desktop/test/external-links.json` 표 하나로 Vitest와 `cargo test`가 함께 확인한다. 메인 창은 **모바일에서만** 설정 파일 대신 Rust에서 만든다: 초기화 스크립트·이동 규칙을 붙이고, iOS는 가장자리 스와이프 뒤로 가기(`WKWebView.setAllowsBackForwardNavigationGestures:`, 기본값 꺼짐, Tauri 설정에 없음)를 켠다. 모바일 설정 파일에 `"app": {"windows": []}`를 두어 설정의 메인 창이 만들어지지 않게 하고(Tauri 설정 병합은 배열을 통째로 바꾼다), Rust가 같은 레이블 `main`으로 만든다. `capabilities/mobile.json`이 `main` 레이블에 걸려 있기 때문이다. 데스크톱도 #117 부터 Rust 에서 만든다: 창 크기 등은 설정 파일의 값을 쓰되 `"create": false` 로 Tauri 가 먼저 만들지 않게 한다. Android에서도 같은 방식이 되는지는 #99 뒤에 확인한다.
   - 그래도 막다른 경우가 남으면 Risks의 대안 ②(앱 위에 남는 네이티브 닫기 버튼)로 간다.
7. **"브라우저로 열기"는 모바일에서도 남긴다.** 웹뷰에서 막히는 화면이 있으면 기본 브라우저(Safari·Chrome)로 연다. `tauri-plugin-opener`가 모바일도 지원한다.
8. **iPhone 앱은 1.0부터 송출(불 피우기)한다(2026-12-31 변경. 처음 계획은 1.1).** 카메라·마이크 사용 이유는 `Info.ios.plist`에 적고, 권한 창은 불 피우기 화면을 열 때 처음 뜬다. 방송이 실수로 끊기지 않게 카메라가 켜진 동안 뒤로 스와이프·당겨서 새로 고침·자동 잠금을 끄고(`ios_go_live.rs`), 링크로 떠날 때는 페이지가 확인을 받는다. 다른 앱으로 가거나 화면을 끄면 iOS가 카메라를 멈추는 것은 막을 수 없어 화면에 안내한다. Android 앱은 아직 권한을 선언하지 않고 불 피우기를 보이지 않는다(#99).
9. **앱은 자기를 알린다.** 앱 웹뷰의 User-Agent 끝에 `TadakLiveApp (<ios|android|macos|windows>)` 표시를 붙인다(데스크톱 두 가지는 #117). Tauri 창 설정 `userAgent`는 기본 UA에 **덧붙이는 게 아니라 통째로 바꾼다**(아래 탐색 결과). 그 값을 쓰면 `Safari/…`·`Mobile/…` 같은 토큰이 사라져 UA를 보고 동작이 갈리는 페이지(미디어·WebRTC 처리)가 달라질 수 있다. 그래서 **그 기기의 기본 UA 전체 + 앱 표시**를 값으로 써야 한다. **[탐색(#55)](https://github.com/zoek1211/tadak-live/issues/55#issuecomment-7649628611)에서 확인:** 설정 `userAgent`는 UA를 **통째로 바꾼다**(wry가 `setCustomUserAgent`로 구현). 그래서 설정 파일의 `userAgent`는 쓰지 않는다. 대신 앱 화면이 시작할 때 `navigator.userAgent`(기본 UA)를 Rust 명령에 넘기고, Rust가 `with_webview`로 `WKWebView.setCustomUserAgent:`(공개 API)에 `기본 UA + " TadakLiveApp (ios)"`를 넣는다. **앱 표시는 언제나 한 번만 붙는다(멱등).** 앱 로컬 화면만 이 명령을 부를 수 있지만(가정 5), Rust는 받은 값을 그대로 믿지 않는다: 길이 상한(예: 512자)을 넘거나 제어문자(CR·LF 등)가 있으면 거부하고, 서버와 같은 패턴 `TadakLiveApp \((ios|android|macos|windows)\)`에 맞는 표시를 **모두** 떼어 내고(앞뒤 공백 정리) 이 기기의 표시를 끝에 한 번만 붙인다. 탐색에서 UA를 바꾼 뒤의 페이지는 `navigator.userAgent`가 표시가 붙은 값을 돌려줬으므로, 웹 화면에서 앱 화면으로 돌아와 다시 시작하면 같은 값이 넘어온다. 이 값이 서버 요청 헤더에 실리는 것까지 확인했다. 참고로 WKWebView 기본 UA에는 원래 `Safari/…` 토큰이 없다(`… Mobile/15E148`로 끝남). Android의 방법은 #99 뒤에 확인한다. 버전은 넣지 않는다. 설정 파일에 적은 버전은 앱 버전과 어긋나기 쉽고, 서버는 버전이 필요 없기 때문이다.
   **형식의 기준은 이 문장이다:** 앱 표시는 정확히 `TadakLiveApp (ios)`, `TadakLiveApp (android)`, `TadakLiveApp (macos)`, `TadakLiveApp (windows)` 중 하나이고, 서버는 `TadakLiveApp \((ios|android|macos|windows)\)` 정규식으로 찾는다(대소문자 구분). 다른 문서·이슈의 표기가 다르면 이 문장을 따른다. 서버는 이 표시를 보고 ① 휴대폰 앱에서 후원("장작 넣기") 영역을 숨기고(지도 공통 결정 4. 데스크톱은 `SPEC-desktop-app.md` 결정 5), ② iOS·macOS·Windows에서 "앱 목록으로" 막대를 보여 준다. 표시를 붙이는 명령은 `app_marker.rs`에 있고, macOS는 iOS와 같은 `setCustomUserAgent:`, Windows는 WebView2 설정의 `UserAgent`를 쓴다. User-Agent는 위조할 수 있지만 **보안 판단에는 쓰지 않고 화면 표시에만** 쓰므로 문제없다. 이 부분은 백엔드 템플릿 변경이 필요하다(2026-12-11 승인).
10. **화면 크기 대응.** 데스크톱 CSS는 최소 너비 720px 창을 기준으로 했다. 폰 너비(360~430px)에서 목록 카드가 한 줄에 하나로 쌓이고, 플레이어 영상이 화면 너비에 맞게 줄어들도록 `styles.css`에 미디어 쿼리를 더한다. iPhone 노치·홈 바 영역은 `env(safe-area-inset-*)`로 비운다.
11. **아이콘은 기존 로고에서 만든다.** `pnpm tauri icon app-icon.svg`가 iOS·Android 아이콘을 `gen/` 안에 만든다.
12. **서버 주소는 데스크톱과 같다.** `VITE_TADAK_API_BASE`(기본 `https://tadak.zoek.im`). 모바일 웹뷰의 출처(iOS `tauri://localhost`, Android `http://tauri.localhost`)에서 `GET /api/broadcasts`는 이미 열려 있다(`SecurityConfig.apiCors`가 모든 출처의 GET 허용). 이 부분은 서버 변경이 없다.
13. **CI는 이 모듈에서 만들지 않는다.** 모바일 빌드를 CI에서 할지는 `android-apk`·`ios-release`에서 정한다. 이 모듈은 로컬 빌드만 확인한다. 기존 `desktop.yml`은 데스크톱 빌드가 깨지지 않는지만 계속 확인한다.

## Tech Stack

- Tauri 2(최신 2.x), Rust stable, `@tauri-apps/cli`, `@tauri-apps/api`, `tauri-plugin-opener`
- 새로 더함: `@tauri-apps/plugin-os` + `tauri-plugin-os`(플랫폼 확인). 2026-12-11 승인. 대안이던 `navigator.userAgent`로 추측하는 방식은 정확하지 않아서 쓰지 않는다.
- Vite + TypeScript(strict), 테스트 Vitest(jsdom)
- 모바일 준비물(로컬): Xcode, Android Studio(SDK·NDK), JDK, Rust 대상 `aarch64-apple-ios`·`aarch64-apple-ios-sim`·`aarch64-linux-android`·`x86_64-linux-android` 등. 정확한 목록은 Tauri 공식 문서 "Prerequisites"의 모바일 절을 따른다.

## Commands

```bash
cd desktop
pnpm install
pnpm test                         # Vitest: 기존 + 플랫폼별 웹 화면 열기
pnpm typecheck                    # tsc --noEmit

# 처음 한 번(gen/ 생성, 커밋함)
pnpm tauri android init
pnpm tauri ios init
pnpm tauri icon app-icon.svg

# 개발 실행
pnpm tauri android dev            # 에뮬레이터 또는 USB 연결 기기
pnpm tauri ios dev                # 시뮬레이터(기기 이름을 물으면 선택)

# 빌드(서명·배포는 다른 모듈)
pnpm tauri android build --apk    # 디버그 서명 APK
pnpm tauri ios build              # Xcode 프로젝트로 빌드(서명 팀 필요 → ios-release)

# 데스크톱이 안 깨졌는지
pnpm tauri build
```

## Project Structure

```
desktop/
  src/
    web.ts                     → 바뀜: 플랫폼이 모바일이면 같은 창 이동, 데스크톱이면 새 창(지금처럼)
    platform.ts                → 새로: 지금 플랫폼(desktop | ios | android)을 한 곳에서 판단
    styles.css                 → 바뀜: 폰 너비 미디어 쿼리, safe-area
  test/
    web.test.ts                → 바뀜: 모바일·데스크톱 경로 각각
  src-tauri/
    tauri.ios.conf.json        → 새로: 식별자, `app.windows: []`(메인 창은 Rust에서 만든다. userAgent 설정은 쓰지 않음, 가정 9)
    tauri.android.conf.json    → 새로: 식별자, `app.windows: []`(같은 이유)
    capabilities/default.json  → 바뀜: platforms 를 데스크톱으로 한정($schema 도 함께 확인)
    capabilities/mobile.json   → 새로: 모바일 main 창 권한(`core:webview:allow-create-webview-window` 없음)
    gen/android/, gen/apple/   → 새로(생성물, 커밋)
    src/lib.rs                 → 바뀜: tauri-plugin-os 등록, 다른 도메인 이동을 브라우저로 돌리는 탐색 가로채기, 모바일 메인 창 생성(초기화 스크립트·이동 규칙·iOS 스와이프 뒤로 가기), 앱 표시 UA 설정 명령
    src/nav_policy.rs          → 새로: 모바일 이동 규칙(허용 출처, 브라우저로 넘김, tadak-external: 풀기). cargo test
    src/external_links.js      → 새로: target="_blank"·window.open 을 tadak-external: 이동으로 바꾸는 초기화 스크립트
src/main/resources/templates/  → 바뀜: 앱 표시를 보고 후원 영역 숨김, iOS "앱 목록으로" 막대, 새 error.html(오류 화면에도 막대)
src/main/java/.../             → 바뀜: User-Agent 의 앱 표시를 화면에 넘기는 인터셉터(처음에는 advice 였으나 @ExceptionHandler 화면에 막대가 빠져 #117 에서 바꿈)
```

## Code Style

```ts
/**
 * 웹 화면 열기. 데스크톱은 앱 안 새 창, 모바일은 창이 하나라 같은 창에서 이동한다.
 * 어느 쪽이든 원격 페이지에는 Tauri 권한이 없다(capabilities 에 remote 출처 없음).
 */
export async function openInApp(url: string, title: string, api: WindowApi = tauriWindows, os: Platform = currentPlatform()): Promise<void> {
  const href = webUrl(url).href;
  // 모바일에는 WebviewWindow 가 없어서 새 창을 만들 수 없다
  if (os !== "desktop") {
    api.navigate(href);
    return;
  }
  // ... 데스크톱: 기존 로직(있으면 앞으로, 없으면 새 창, 실패하면 브라우저)
}
```

- 플랫폼 판단은 `platform.ts` 한 곳에서만 한다. 다른 파일이 `navigator.userAgent`를 직접 보지 않는다. 가정 9의 "기본 UA를 Rust 명령에 넘기기"도 `platform.ts`의 함수 하나가 맡는다(UA를 읽는 곳은 여전히 이 파일뿐).
- 플랫폼과 창 API는 **인자로 주입**한다(지금 `WindowApi`처럼). 그래야 Vitest에서 모바일 경로를 시뮬레이터 없이 테스트할 수 있다.
- 사용자 글은 `textContent`로만, 화면 문구는 한국어(CODING_STANDARDS, 기존 규칙 그대로).
- Rust 쪽은 플러그인 등록, 탐색 가로채기(다른 도메인은 브라우저로), 모바일 메인 창 생성과 새 창 요청 우회(초기화 스크립트 + `tadak-external:`), 앱 표시 UA 설정 명령, 로그인 여부 확인 명령(#170) 외 로직을 두지 않는다(최소 셸).

## Testing Strategy

- **Vitest(단위):** `openInApp` — 모바일이면 `navigate`를 부르고 새 창을 만들지 않음, 데스크톱이면 기존 동작 유지(있는 창은 앞으로, 실패하면 브라우저). `http(s)`가 아닌 주소는 두 경로 모두 거부. `currentPlatform()`이 알 수 없는 값을 `desktop`으로 처리.
- **서버(JUnit·MockMvc):** User-Agent에 앱 표시가 있으면 시청 화면에 후원 영역이 없고, 없으면 지금처럼 있음. iOS 표시일 때만 "앱 목록으로" 막대가 보임. 없는 주소(404)와 권한 없는 요청(403, Spring Security 필터 단계에서 나는 오류)도 `error.html`로 그려지고 iOS 표시일 때 막대가 보임. 보안 필터 단계 오류는 다른 경로를 탈 수 있으므로 반드시 따로 확인한다.
- **타입·빌드:** `pnpm typecheck`, `pnpm tauri build`(데스크톱 회귀), `pnpm tauri android build --apk`, `pnpm tauri ios build`.
- **수동(사용자와):** iOS는 시뮬레이터와 **사용자 iPhone 실기기**, Android는 **에뮬레이터만**(Android 실기기 없음). 아래 Success Criteria 3~11번.

## Boundaries

- **Always:** TS 로직은 테스트 먼저, 플랫폼·창 API 주입, capabilities 최소, 데스크톱 동작 유지, `gen/` 커밋, 사용자 글 `textContent`.
- **Ask first:** 가정 9를 넘는 백엔드 변경, 위 외의 의존성 추가, 새 권한(카메라·마이크·알림 등) 선언, CI 워크플로 추가·변경, 프런트엔드 프레임워크 도입.
- **Never:** 원격 웹 페이지에 Tauri IPC 허용, 앱에 비밀 값(키·인증서) 넣기, 서명 인증서·키스토어 커밋, 1.0에 후원 넣기(의도 "하지 않는 것"), 데스크톱 식별자 변경, `zoek1211/chzzk` 수정.

## Success Criteria

1. `pnpm test`·`pnpm typecheck` 통과. 데스크톱 `pnpm tauri build`가 여전히 성공하고 데스크톱 동작(웹 화면 새 창)이 그대로다.
2. `src-tauri/gen/android`·`gen/apple`이 커밋돼 있고, 모바일 식별자가 `im.zoek.tadaklive`이다(2026-12-18 변경, 결정 3).
3. iOS 시뮬레이터와 Android 에뮬레이터에서 앱이 열리고 공개 서버의 방송 목록이 "지금 타는 중"·"다시 보기"로 보인다. 폰 너비에서 가로 스크롤이 없고, iPhone 노치·홈 바에 내용이 가려지지 않는다.
4. 녹화방송을 누르면 앱 안에서 재생되고 탐색이 된다.
5. "로그인"을 누르면 같은 창에서 로그인 화면으로 이동하고, 로그인한 뒤 라이브 시청 화면에서 댓글을 쓸 수 있다(쿠키 유지).
6. 앱에서 연 시청 화면에 **후원 영역이 보이지 않는다.** 같은 화면을 일반 브라우저로 열면 후원 영역이 그대로 있다.
7. 웹 화면에서 앱 목록으로 돌아갈 수 있다. Android는 뒤로 가기 버튼, iOS는 "앱 목록으로" 막대(`tauri://localhost/`로 직접 이동, #55에서 시뮬레이터 확인)를 쓴다. **오류 화면(404·500), 다른 도메인 링크, 서버에 닿지 않을 때도** 앱을 강제 종료하지 않고 돌아갈 수 있다. `target="_blank"` 링크(회원가입의 이용약관)를 누르면 기본 브라우저에서 열린다.
8. 앱에서 연 원격 페이지는 Tauri 명령을 부를 수 없다(capabilities에 원격 출처 없음).
9. 앱이 보낸 요청의 User-Agent가 기기 기본 UA로 시작하고 `TadakLiveApp (ios)`(Android는 `TadakLiveApp (android)`)로 **한 번만** 끝난다. 웹 화면 → 앱 화면 → 웹 화면을 오가도 표시가 겹치지 않는다.
10. 라이브 방송이 있을 때 **iPhone 실기기** 앱 안에서 시청 화면의 영상이 재생된다(WebRTC 수신). Android는 에뮬레이터 결과로 판단한다. 안 되면 "브라우저로 열기"로 볼 수 있고, 그 사실을 Risks에 기록한다.
11. iPhone 앱에서 불을 피우면 다른 기기에서 Wi-Fi와 이동통신 모두 영상·소리가 나온다. 방송 중 스와이프·당기기로 끊기지 않고, 링크를 누르면 먼저 묻는다. Android 앱은 카메라·마이크 권한을 선언하지 않는다(`AndroidManifest.xml` 확인).
12. README 데스크톱 앱 절 옆에 모바일 개발 실행 방법(준비물, `android dev`·`ios dev`)이 있다.

## Out of Scope (Deferred)

- Android 앱 송출(카메라·마이크 권한, 실기기 WebRTC 송신) → #99 뒤
- iPad 지원 → iPhone 전용으로 낸다(`TARGETED_DEVICE_FAMILY` 1)
- 모바일 후원 → 결정 7. 앱에서는 빼고 웹에만 둔다. Apple 인앱결제(StoreKit, 소모성 상품 "장작", 서버 영수증 검증)는 1월 이후 별도 스펙 후보
- 서명, App Store Connect, TestFlight, 심사 → `ios-release`
- 서명한 APK, Releases, 다운로드 페이지 → `android-apk`
- 신고·차단·탈퇴·개인정보처리방침 화면 → `ugc-moderation`, `account-deletion`, `legal-pages`(이 모듈은 그 화면으로 가는 길만 보장)
- 모바일 CI 빌드 → 배포 모듈에서 결정
- 푸시 알림, 딥 링크, 앱 안 설정 화면 → V2
- 태블릿 전용 레이아웃 → 폰 레이아웃이 늘어나는 것으로 충분

## Risks

| 위험 | 영향 | 대응 |
|---|---|---|
| iOS에서 원격 페이지 → 앱 로컬 주소(`tauri://localhost`)로 돌아가는 이동이 막힘 | 상 | **해소:** 시뮬레이터에서 `location.href`와 `<a href>` 링크 클릭 둘 다 직접 돌아왔고(#55), **결과(#58):** 2026-12-13 iPhone 실기기에서 서버 막대를 손가락으로 눌러 앱 목록으로 돌아왔다. 아래 대안은 쓰지 않았다. 막혔다면 쓸 대안 순서: ① 막대가 `history.back()`으로 앱 첫 화면까지 되돌림 ② 앱 화면 위에 남는 네이티브 닫기 버튼(Rust/Swift 쪽 작업이라 일정 영향) ③ 웹 화면을 전부 "브라우저로 열기"로 돌림(Apple 4.2 위험 증가) |
| 모바일 웹뷰에서 라이브 WebRTC 수신이 안 됨 | 중 | iOS WKWebView는 14.3부터 WebRTC 지원(iPhone 실기기로 확인). Android는 실기기가 없어 에뮬레이터로만 확인. 안 되면 "브라우저로 열기"로 시청. **확인(#55):** iPhone 앱 안에서 영상이 나온다(방송 기기와 같은 Wi-Fi). 서버에 TURN 이 없어 셀룰러처럼 다른 NAT 에서는 실패할 수 있다 → [#113](https://github.com/zoek1211/tadak-live/issues/113) |
| iOS 당겨서 새로 고침(#109)이 입력 중인 글·연결을 날림 | 중 | 맨 위에서 조금 더 당기면 확인 없이 `reload` 한다. 댓글·로그인·회원가입 폼에 쓰던 글이 사라지고, 라이브 시청은 WebRTC 를 다시 맺는다. 불 피우기에서는 **방송을 끊으므로**, 카메라나 마이크가 켜져 있으면 새로 고치지 않는다(`ios_refresh.rs`). 그 밖의 화면은 iPhone 확인에서 실제로 얼마나 쉽게 일어나는지 본다(#109) |
| Android 모바일 빌드 환경 구축(SDK·NDK·JDK 버전)에 시간 소요 | 중 | 첫 날 `android init`·`android dev`까지 확인. 막히면 iOS를 먼저 진행 |
| `userAgent` 설정이 기본 UA를 통째로 바꾸거나 모바일에서 적용되지 않음 | 중 | **iOS 해소(#55):** 통째로 바꾸는 것을 확인했고, 기본 UA + 앱 표시를 `setCustomUserAgent:`로 넣는다(가정 9). Android는 #99 뒤. 대안: 앱이 웹 주소에 `?app=ios` 쿼리를 붙이고 서버가 쿠키에 기억 |
| iOS에서 우리 템플릿이 아닌 화면(오류·외부 사이트·오프라인)에 갇힘 | 상 | 가정 6의 책임 분담(서버 `error.html`, 앱 탐색 가로채기·이동 전 연결 확인·새 창 요청 우회). **확인(#55, #58 이전):** 404는 Spring 기본 Whitelabel 화면(막대 없음)이었다. 이 화면에서도 Rust `eval`로 넣은 이동(`tauri://localhost/`)으로 앱 화면에 돌아왔다. **결과(#58·#59):** `error.html` 뒤 iPhone 에서 남는 막다른 화면이 없어 아래 대안은 쓰지 않았다(Open Question 4 닫음). **보류한 대안:** 그래도 막다른 화면이 남으면, 네이티브 닫기 버튼 대신 앱이 페이지 로드 때 Rust `eval`로 막대를 직접 넣는 방법이 될 수 있다. 스크립트를 넣는 쪽은 앱(Rust)이고 페이지는 여전히 Tauri 명령을 부를 수 없으므로 가정 5의 보안 경계는 그대로다. 채택하면 넣는 스크립트는 **고정 문자열**로 두고 페이지의 값(주소·제목 등)을 섞지 않는다. 채택하면 가정 6의 대안 순서도 고친다 |
| `target="_blank"` 링크가 iOS 앱에서 아무 반응 없음 | 중 | `on_new_window`는 모바일 미지원(#56에서 확인). 초기화 스크립트가 `tadak-external:` 이동으로 바꿔 브라우저로 연다(가정 6). 스크립트가 못 잡는 새 창 요청(예: 폼의 `target="_blank"`)은 여전히 반응이 없다. 데스크톱 앱의 웹 창에서도 같은 일이 생기는지는 따로 확인 |
| **App Store 4.2(최소 기능) 반려.** 로그인·댓글·라이브 시청이 모두 웹 화면이고 네이티브 화면은 목록뿐이라(결정 8) 웹사이트를 감싼 앱으로 보일 수 있음 | 상 | 결정 6 참고. 반려되면 네이티브 화면을 보강해 다시 제출 |
| 데스크톱 CSS 변경이 데스크톱 화면을 깨뜨림 | 낮 | 미디어 쿼리는 좁은 화면에만 적용, 데스크톱 수동 확인 |

## Decisions (2026-12-11 승인)

1. **모바일 식별자 `im.zoek.tadaklive`** — 스토어에 한 번 올리면 못 바꾼다(`im.zoek.tadak`에서 바꾼 이유는 결정 3).
2. **`tauri-plugin-os` 추가** — 플랫폼 판단용.
3. **백엔드 템플릿 변경 포함** — 앱 표시(User-Agent)를 보고 후원 영역 숨김, iOS "앱 목록으로" 막대. 보안 판단에는 쓰지 않는다.
4. **웹 화면은 같은 창 이동** — 2026-12-12 탐색(#55, 시뮬레이터)에서 원격 페이지 → 앱 화면 직접 이동이 확인돼 유지한다. 실기기에서도 확인했다(#55 ⑤ 같은 창 시청, #58 막대로 복귀).
5. **돌아가기 책임 분담(2026-12-11)** — 서버는 모든 HTML 화면(오류 포함)에 막대, 앱은 다른 도메인 차단과 이동 전 연결 확인. 가정 6.
6. **4.2 반려 대응(2026-12-11)** — 외부 베타는 2026-12-31에 뺐다(`SPEC-ios-release.md` 결정 5). 정식 심사 재제출 전 1순위 보강은 시청 화면의 **댓글 읽기를 앱 화면으로** 그리는 것이다. 이미 있는 JSON API(`GET /broadcasts/{id}/comments`, `GET /live/{id}/comments`)를 쓴다. 다만 이 두 경로는 `/api/**` 밖이라 `SecurityConfig.apiCors()`의 CORS 허용을 받지 못해 앱 출처(`tauri://localhost`, `http://tauri.localhost`)의 요청이 막힌다. 그래서 **서버 작업이 필요하다:** 두 GET 경로를 CORS 허용에 더하거나 `/api/**` 아래로 옮긴다. `apiCors`는 `allowCredentials=false`라 앱 출처 요청에는 로그인 쿠키가 실리지 않으므로, 응답의 `mine`(내가 쓴 댓글인지)은 앱에서 항상 `false`다. 댓글 읽기 화면은 `mine`에 기대지 않게 만든다(수정·삭제 버튼은 웹 화면에서). 댓글 쓰기와 로그인은 로그인 API가 필요해 별도 스펙으로 한다. 심사 메모에는 네이티브 화면(목록)과 웹 화면을 쓰는 이유를 적는다. **결정 8 뒤의 순서(2027-01-01):** 휴대폰에는 댓글을 붙일 앱 시청 화면이 없으므로, 반려되면 ① 목록에서 앱 플레이어를 다시 열고(`main.ts`의 `onOpenRecorded` 분기를 되돌린다. 플레이어와 삭제 코드는 데스크톱이 쓰고 있어 남아 있다) ② 그 안에 위의 댓글 읽기를 그린다.
7. **모바일 앱에서는 후원을 뺀다(2026-12-11).** 앱 표시가 있으면 시청 화면의 후원 프래그먼트(`fragments/donations`)를 그리지 않는 것으로 끝낸다. 서버가 `POST /donations`를 앱 표시로 거절하는 코드는 **만들지 않는다.** 근거는 후원 관련 경로를 하나씩 확인한 결과다(2026-12-11).
   | 경로 | 앱에서 닿을 수 있나 |
   |---|---|
   | `POST /donations`(주문 만들기) | 주소창 이동은 GET이라 POST를 보낼 수 없다. 이 요청을 보내는 곳은 `fragments/donations.html`의 스크립트뿐이고, 이 프래그먼트는 `live/watch.html`·`broadcasts/detail.html` 두 곳에서만 쓰인다. 둘 다 앱 표시가 있으면 그리지 않는다 |
   | `GET /donations/success` | 토스가 결제 후 돌려보내는 주소. `paymentKey`·`orderId`·`amount`가 필요하고 서버가 토스에 승인을 다시 확인하므로(ADR 0003), 주소를 직접 열어도 후원이 생기지 않는다 |
   | `GET /donations/fail` | 실패 안내만 보여 준다 |
   | `POST /donations/webhook` | 토스 서버가 부르는 경로라 앱과 관계없다 |
   그래서 앱 안에서 결제를 시작할 방법이 없다. #58 구현 때 다른 템플릿에 후원 링크가 새로 생기지 않았는지 다시 확인하고, 앱 표시로 두 시청 화면을 요청하면 후원 영역이 없다는 테스트를 둔다.
   - 방식을 바꾸지 않은 이유: Apple 인앱결제는 네이티브 플러그인·상품 등록·서버 영수증 검증이 필요해 이번 달 일정에 맞지 않는다. 외부 결제 링크는 한국 스토어에서 별도 권한 신청이 필요하다. "개인 간 선물" 예외(3.2.1)는 방송을 보며 주는 후원에 적용된다는 확신이 없다. 지금 후원이 토스 **테스트** 결제라 미완성 기능(2.1)으로 보일 위험도 있다.
   - 웹(브라우저)의 후원은 그대로 둔다.
8. **휴대폰에서는 다시 보기도 웹 화면으로 바로 연다(2027-01-01).** 목록에서 누르면 앱 플레이어를 거치지 않고 `/broadcasts/{id}`로 간다. 영상·댓글·수정·삭제·신고·차단이 한 화면에 있다.
   - 이유: 빌드 4를 iPhone에서 써 보니 앱 플레이어에 "댓글·수정·삭제"(웹 화면으로 감)와 "삭제"(#202)가 따로 있어, 같은 영상의 할 일이 두 화면으로 나뉘어 헷갈렸다.
   - 앱 플레이어에 댓글·수정을 새로 만들지 않은 이유: 웹 화면에 이미 있는 기능을 두 벌로 만들고 함께 고쳐야 한다.
   - 대가: 앱이 직접 그리는 화면이 목록만 남아 App Store 4.2 반려 위험이 커진다. 반려되면 결정 6의 순서대로 앱 화면을 보강한다.
   - 앱 목록이 있는 앱(iOS·데스크톱)에서는 시청 화면의 "목록으로"와 다시 보기 삭제가 웹 목록 대신 앱 목록으로 간다. 삭제는 `broadcasts/deleted.html`이 앱 로컬 주소로 옮긴다.
   - 데스크톱은 앱 플레이어와 그 안의 삭제를 그대로 쓴다.

## Open Questions

1. ~~iOS에서 원격 페이지 → 앱으로 돌아오는 방법~~ → 2026-12-12 탐색(#55) 답: **`tauri://localhost/`로 직접 이동하면 된다**(시뮬레이터). 2026-12-13 iPhone 실기기에서 서버 막대를 손가락으로 눌러 확인(#58).
2. ~~테스트용 실기기~~ → 2026-12-11 답: **iPhone만 있음.** iOS는 실기기로, Android는 에뮬레이터로만 확인한다.
3. ~~앱 표시일 때 후원 시작 요청도 서버가 거절할지~~ → 2026-12-11 결정 7로 닫음: **거절하지 않는다.**
4. ~~서버 막대가 없는 막다른 화면이 구현 뒤에도 남으면, 앱이 Rust `eval`로 막대를 직접 넣을지~~ → 2026-12-13 닫음: **넣지 않는다.** `error.html`(#58)이 404·403·500 을 같은 레이아웃으로 그리고, 컨트롤러가 낸 404·403(삭제된 방송·남의 방송)도 `sendError` 로 여기에 온다(#114). 서버에 닿지 않으면 앱이 이동 전에 막고 안내한다(#56). 다른 도메인은 브라우저로 넘긴다. iPhone 실기기에서 남는 막다른 화면을 찾지 못했다(#59).
