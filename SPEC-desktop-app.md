# Spec: desktop-app — V1

Status: implemented (2026-11-22, 웹 화면을 같은 창에서 열기 2026-12-31 #117, 완료 기준 9번 Windows 실기기 확인은 보류) · 모듈 지도: `CAPABILITY-MAP.md` · 의도: `docs/intent/oci-deploy.md`(B 방식: 자체 화면) · 쓰는 API: `SPEC-broadcast-api.md`(implemented)

## Objective

Windows·macOS용 **타닥 라이브 데스크톱 앱**을 만든다. 앱은 배포한 백엔드의 `GET /api/broadcasts` 로 방송 목록을 받아 **자기 화면에 그리고**, 녹화방송은 **앱 안 플레이어로 재생**한다. 라이브 시청·로그인·댓글·후원은 앱에서 해당 웹 화면을 연다. `main` 에 푸시하면 GitHub Actions가 설치 파일을 빌드해 GitHub Releases에 올린다.

사용자:
- **시청자(Windows x64, macOS Apple Silicon·Intel):** 설치하고 열면 방송 목록이 보이고, 녹화방송을 바로 재생하고, 라이브는 눌러서 본다.
- **운영자:** `main` 에 합치면 새 버전 설치 파일이 Releases에 생긴다. 다운로드 페이지(`download-page`)는 고정 주소로 최신 파일을 가리킨다.

## 가정

1. **Tauri 2 + 바닐라 TypeScript(Vite).** 의도 문서의 후보 그대로. 프런트엔드 프레임워크(React 등)는 쓰지 않는다. 화면이 목록·플레이어 두 개뿐이고 의존성을 줄이기 위해서다. 로컬에 Rust 1.99, Node 26, pnpm 12가 이미 있다.
2. **코드는 이 저장소 `desktop/`.** 백엔드 빌드(Gradle·Docker)와 섞이지 않게 `.dockerignore` 에 `desktop/` 을 더한다.
3. **서버 주소는 빌드할 때 정한다.** 기본값 `https://129-221-138-89.sslip.io`, 워크플로 변수 `TADAK_HOST` 로 주입(`VITE_TADAK_API_BASE`). 앱 안 설정 화면은 두지 않는다. `custom-domain` 으로 주소가 바뀌면 새 버전을 배포한다(자동 업데이트는 V2).
4. **화면은 두 개.**
   - **목록:** 웹 홈과 같은 두 줄 — "지금 타는 중"(방송 중 라이브, "불가에 N명"), "다시 보기"(녹화방송). 종료된 라이브는 API에는 있지만 앱에서는 숨긴다(볼 수 있는 게 없음). 30초마다, 그리고 창이 다시 앞으로 올 때 새로 불러온다. 서버에 닿지 않으면 한국어 안내와 "다시 시도" 버튼.
   - **녹화방송 플레이어:** HTML `<video>` 로 `playbackUrl` 재생(탐색은 서버의 Range 206), 제목·방송한 사람·등록 시각, 댓글 읽기·쓰기, 내 영상의 제목 수정·삭제, 남의 영상의 신고·차단(2027-01-01, `SPEC-mobile-app.md` 결정 8), "장작 넣기는 웹에서" 버튼.
5. **웹 화면은 앱 창 하나에서 이동해 연다**(2026-12-31 변경, #117. 처음에는 `WebviewWindow` 새 창이었으나 "창이 여러 개 뜨면 이상하다"는 사용자 요청으로 모바일과 같은 방식으로 바꿨다). 라이브 카드나 "웹에서 열기"를 누르면 서버에 닿는지 확인한 뒤 메인 웹뷰가 그 주소로 이동한다. 로그인 쿠키는 이 웹뷰 하나에 남고 사용자 브라우저와는 따로다.
   - **앱 표시:** User-Agent 끝에 `TadakLiveApp (macos)` 또는 `TadakLiveApp (windows)` 를 붙인다. 형식과 붙이는 방법의 기준은 `SPEC-mobile-app.md` 가정 9. 둘로 나누는 이유는 앱 로컬 화면의 주소가 다르기 때문이다(macOS `tauri://localhost/`, Windows `http://tauri.localhost/`: 설정 `useHttpsScheme` 을 켜지 않은 Tauri 기본값). 데스크톱에서 표시를 붙이지 못하면 막대가 없어 돌아올 수 없으므로, 앱에서 열지 않고 기본 브라우저로 열고 안내한다.
   - **돌아오는 길:** 서버가 모든 화면(오류 화면 포함) 맨 위에 "앱 목록으로" 막대를 그리고, 로고도 앱 목록으로 간다. 뒤로 가기는 macOS `⌘[`(메뉴 "이동")·트랙패드 스와이프·마우스 뒤로 버튼, Windows `Alt+←`·마우스 뒤로 버튼(WebView2 기본 동작)이다.
   - **"브라우저로 열기"** 는 막대 오른쪽에 있고 데스크톱 앱에서만 보인다. 지금 보는 화면을 기본 브라우저로 연다. 앱 화면의 라이브 카드·플레이어에 있던 버튼도 그대로 둔다. 댓글 오류처럼 폼을 보낸 결과 화면은 그 주소를 GET 으로 열 수 없어서 홈(`/broadcasts`)을 연다.
   - **이동 규칙:** 모바일과 같은 `nav_policy.rs`·`external_links.js` 를 쓴다. 웹뷰 안에서 이동해도 되는 곳은 서버, 앱 로컬 화면, 디버그 빌드의 개발 서버뿐이다. 사용자가 누른 다른 출처 링크와 새 창 요청은 브라우저(`mailto:` 는 메일 앱)로 넘기고, 나머지는 막는다. 스크립트가 못 잡은 새 창 요청은 `on_new_window` 가 받아 `http(s)` 주소만 브라우저로 연다.
   - **옛 앱:** 이 변경 전에 설치한 앱은 앱 표시가 없고 웹 화면을 새 창으로 연다. 서버는 이 앱을 브라우저로 보고 막대 없이 결제까지 지금처럼 보여 준다.
6. **디자인은 웹과 같은 타닥 브랜드.** 색은 `app.css` 의 토큰(`--bg #16120f`, `--surface`, `--accent #ff7a2f`, `--ember #ffc56b` 등)을 그대로, 글꼴 Noto Sans KR, 불꽃 로고, 문구는 디자인 시안의 대응표(지금 타는 중·다시 보기·불가에 N명·장작 넣기)를 따른다. 글꼴은 앱에 넣는다(Google Fonts 요청 없이).
   - 2026-12-20 갱신: 웹 개편(밤 캠프장, `DESIGN.md`)에 맞춰 색은 `tokens.css`의 OKLCH 값을 16진수로 옮긴 것(바탕 `#110905`, 불빛 `#ffa746` 등), 글꼴은 Gowun Batang(제목)과 Pretendard(본문)를 앱에 포함, 로고는 타닥이(`docs/tadagi.md`)로 바꿨다.
   - 2026-12-20 다시 갱신: 앱 목록을 웹 홈과 같은 모양(큰 제목, 별과 소나무 숲, 숲 앞의 큰 라이브 화면, 장작 위 타닥이, 옆에 앉기, 다시 보기 줄)으로 바꿨다. 색은 16진수 사본 대신 웹 `tokens.css`·`base.css`를 `styles.css`가 직접 불러온다(Vite 가 빌드 때 합친다). 그래서 `desktop.yml` 경로 필터에 두 파일을 더했다. 머리글 메뉴도 웹과 같이 불 피우기·다시 보기 올리기·로그인·회원가입이다. 웹 토큰의 `oklch()` 색은 WebKit 15.4 부터라, `vite.config.ts` 의 `build.cssTarget: ["safari14"]` 로 빌드 때 앱이 읽을 수 있는 색으로 바꾼다(최소 iOS 15.0, macOS 11). 휴대폰 앱은 송출하지 않으므로(SPEC-mobile-app.md 가정 8) 불 피우기 버튼을 그리지 않는다. 두 약속은 확인 장치로 지킨다: `pnpm build` 끝의 `scripts/check-css-compat.mjs` 가 결과 CSS 에 `oklch(` 가 남으면 실패하고, `test/native-colors.test.ts` 가 네이티브 색 사본(lib.rs 바탕색, iOS 실행 화면, 새로 고침 스피너, 앱 아이콘)을 `tokens.css` 와 비교한다.
   - 2026-12-26 갱신(#160, #161): 머리글 메뉴 이름을 "다시 보기 올리기"에서 "영상 올리기"로 줄였다(휴대폰 한 줄에 메뉴가 다 들어가게). 버튼 모양은 불 피우기 하나만 두고 영상 올리기는 글자 링크(ghost)다. 불 피우기가 없는 휴대폰 앱에서는 영상 올리기가 맨 앞이라 테두리 버튼으로 남긴다. 눌러서 여는 창 제목은 도착 화면 제목 "다시 보기 올리기" 그대로다.
7. **보안:** 앱 화면(목록·플레이어)에는 원격 스크립트를 싣지 않는다. CSP는 `connect-src`·`media-src` 를 서버 주소와 외부 영상(`https:`)으로 제한. 같은 창에 열린 원격 웹 화면에는 Tauri IPC(앱 명령)를 열지 않는다(capabilities에 `remote` 출처 없음, `test/capabilities.test.ts` 가 확인). 그래서 브라우저로 여는 일은 명령이 아니라 이동 규칙(가정 5)이 맡는다. API 응답의 사용자 글(제목·닉네임)은 `textContent` 로만 넣는다(CODING_STANDARDS).
8. **설치 파일:** Windows는 NSIS `.exe`(x64), macOS는 유니버설 `.dmg`(arm64+x64 한 파일). 코드 서명은 하지 않는다(유료). macOS는 **ad-hoc 서명**(`signingIdentity: "-"`)만 해서 Apple Silicon에서 "손상된 앱" 대신 "확인되지 않은 개발자" 경고가 뜨게 한다. 경고 우회 안내는 `download-page` 몫이고, 이 모듈은 README에 짧게 적는다.
9. **버전과 배포:** `main` 푸시마다 `desktop/**` 이 바뀌었을 때만 빌드한다(경로 필터). 버전은 `0.1.<워크플로 실행 번호>`. GitHub Release `desktop-v0.1.N` 을 만들고 "latest"로 표시한다. 다운로드 페이지가 고정 주소로 가리키도록 파일 이름을 고정한다: `Tadak-Live-windows-x64-setup.exe`, `Tadak-Live-macos-universal.dmg` → `https://github.com/zoek1211/tadak-live/releases/latest/download/<파일>`.
10. **PR에서는 빌드만 확인한다.** `desktop/**` 를 바꾸는 PR에서 테스트·타입 검사·화면 빌드(`pnpm build`)를 돌린다. Windows·macOS 앱 빌드(릴리스 없이)는 앱 껍데기에 영향을 주는 파일(`desktop/src-tauri/**`, `desktop/package.json`, `desktop/pnpm-lock.yaml`, 이 워크플로)이 바뀐 PR에서만 돌린다. 화면 코드는 Rust 빌드를 깨뜨릴 수 없고, macOS universal 빌드가 PR마다 5분 남짓 걸렸기 때문이다(#104). main 푸시는 항상 앱 빌드 후 Release를 만든다. 기존 `ci.yml`·`deploy.yml` 은 바꾸지 않고 새 워크플로를 둔다.
11. **백엔드 변경 없음.** 필요한 API·CORS·Range는 `broadcast-api` 에서 끝났다. (2026-12-31 #117 예외: 앱 표시를 보고 막대·후원 버튼을 바꾸는 템플릿. #170 예외: 로그인 여부 API 하나, Decisions 4.)

## Tech Stack

- Tauri 2(최신 2.x), Rust stable, `@tauri-apps/cli`, `@tauri-apps/api`
- Vite + TypeScript(strict), 테스트 Vitest(jsdom)
- 패키지 관리 pnpm(`desktop/pnpm-lock.yaml`)
- CI: `tauri-apps/tauri-action`, 러너 `windows-latest`(x64), `macos-latest`(유니버설: `aarch64-apple-darwin` + `x86_64-apple-darwin`)

## Commands

```bash
cd desktop
pnpm install
pnpm test                    # Vitest: API 파싱·목록 정리·시각 표시·화면 그리기
pnpm typecheck               # tsc --noEmit
pnpm tauri dev               # 로컬 실행(기본: 공개 서버). 로컬 서버: VITE_TADAK_API_BASE=http://localhost:8080 pnpm tauri dev
pnpm tauri build             # 이 Mac용 빌드(.app/.dmg)
pnpm tauri build --target universal-apple-darwin
```

## Project Structure

```
desktop/
  package.json, pnpm-lock.yaml, tsconfig.json, vite.config.ts
  index.html                 → 목록·플레이어 화면 틀(한 페이지, 화면 전환은 상태로)
  src/
    api.ts                   → fetchBroadcasts(base): 응답 검증·변환(타입 BroadcastList)
    list.ts                  → 목록 화면 그리기(지금 타는 중·다시 보기), 종료 라이브 숨김
    player.ts                → 녹화방송 플레이어
    web.ts                   → 웹 화면을 같은 창에서 열기, 브라우저로 열기
    format.ts                → 시각 표시(yyyy-MM-dd HH:mm, Asia/Seoul — 웹과 같은 형식)
    main.ts, styles.css, fonts/
  test/                      → *.test.ts (Vitest)
  src-tauri/
    Cargo.toml, tauri.conf.json, capabilities/, icons/, src/main.rs
    Info.macos.plist         → macOS 카메라·마이크 사용 설명(권한 창에 보이는 글). iOS 빌드에 섞이지 않게 `Info.plist` 라는 이름은 쓰지 않는다
    Entitlements.macos.plist → macOS 서명에 넣는 카메라·마이크 권한(hardened runtime 이 막는 것을 연다)
    src/main_window.rs       → 메인 창의 공통 규칙(이동 규칙·초기화 스크립트·바탕색)
    src/desktop_window.rs    → 데스크톱 메인 창(새 창 요청, 스와이프·⌘[ 뒤로 가기)
    src/leave_confirm.rs     → 방송 중 떠나기 확인 창(macOS. wry 가 만들지 않는 `beforeunload`·`confirm()` 창, WebKit 이 묻지 않는 앱 목록으로의 이동)
    src/app_marker.rs        → 앱 표시 User-Agent 를 붙이는 명령
.github/workflows/desktop.yml → PR: 테스트·화면 빌드(+ src-tauri·의존성 변경 시 앱 빌드) / main 푸시(desktop/** 변경): 빌드·Release
.dockerignore                 → desktop/ 추가
README.md                     → 데스크톱 앱 절(설치 파일, 로컬 실행, 배포 방식, 서명 없음)
```

## Code Style

```ts
/** 서버 목록 API(계약: SPEC-broadcast-api.md). 모르는 필드는 무시하고, 필요한 필드가 없으면 오류로 본다. */
export async function fetchBroadcasts(base: string, fetchImpl: typeof fetch = fetch): Promise<BroadcastList> {
  const response = await fetchImpl(`${base}/api/broadcasts`, { headers: { Accept: "application/json" } });
  if (!response.ok) throw new ApiError(`목록을 불러오지 못했습니다(${response.status}).`);
  return parseBroadcastList(await response.json());
}
```

- 사용자 글은 `textContent` 로만. `innerHTML` 에 응답 값을 넣지 않는다.
- 화면 문구는 한국어, 오류는 무엇을 하면 되는지 한 문장(CODING_STANDARDS).
- Rust 쪽은 창 만들기, 이동 규칙, 앱 표시, 로그인 여부 확인(Decisions 4) 외 로직을 두지 않는다(최소 셸).

## Testing Strategy

- **Vitest(단위·DOM):** `parseBroadcastList`(정상·모르는 필드 무시·필수 필드 없음 → 오류), 목록 정리(방송 중만 "지금 타는 중", 종료 숨김, 녹화 순서 유지), 시각 표시(UTC → `yyyy-MM-dd HH:mm` 서울), 목록 그리기(제목에 `<script>` 를 넣어도 글자로 보임, "불가에 N명", 빈 목록 안내), 서버 오류 시 안내·다시 시도.
- **타입:** `pnpm typecheck`.
- **빌드:** PR 워크플로가 Windows·macOS 빌드 성공을 확인.
- **수동(사용자와):** 공개 서버를 가리키는 실제 앱으로 목록 표시, 녹화방송 재생·탐색, 라이브 카드 → 같은 창, 막대·`⌘[`·스와이프로 목록 복귀, 로그인 유지와 댓글, "브라우저에서 장작 넣기"가 브라우저를 여는지. macOS는 이 Mac에서, Windows는 사용자 PC 또는 Windows가 없으면 CI 빌드 산출물 설치까지만.

## Boundaries

- **Always:** 테스트 먼저(TS 로직), 사용자 글 `textContent`, CSP·capabilities 최소, 비밀 값 없음(앱에 키를 넣지 않음), 파일 이름 고정.
- **Ask first:** 프런트엔드 프레임워크·큰 의존성 추가, 서버(백엔드) 변경, 기존 `ci.yml`·`deploy.yml` 변경, 자동 업데이트·트레이 같은 범위 확장, 릴리스를 지우거나 덮어쓰는 일, 첫 Release 공개.
- **Never:** 코드 서명 인증서·Apple 계정 사용(유료), 원격 웹 화면에 Tauri IPC 허용, 앱 안에 로그인·댓글·후원·송출을 다시 만드는 일(의도 문서 "하지 않는 것"), `zoek1211/chzzk` 수정.

## Success Criteria

1. `main` 에 `desktop/**` 변경이 들어가면 워크플로가 Windows `.exe` 와 macOS 유니버설 `.dmg` 를 만들고 Release `desktop-v0.1.N`(latest)에 올린다. `desktop/**` 가 안 바뀐 푸시는 앱을 빌드하지 않는다.
2. `https://github.com/zoek1211/tadak-live/releases/latest/download/Tadak-Live-windows-x64-setup.exe` 와 `…/Tadak-Live-macos-universal.dmg` 가 최신 파일을 내려준다.
3. macOS(이 Mac, Apple Silicon)에서 `.dmg` 설치 후 "확인되지 않은 개발자" 경고를 넘기면 열리고, 공개 서버의 방송 목록이 "지금 타는 중"·"다시 보기"로 보인다. 방송 중 라이브에는 "불가에 N명".
4. 녹화방송을 누르면 앱 안에서 재생되고 탐색(앞뒤로 넘기기)이 된다.
5. 라이브 카드·"웹에서 열기"는 해당 웹 화면을 **같은 창에서** 열고(창은 늘 하나), "앱 목록으로" 막대와 뒤로 가기로 목록에 돌아온다. 한 번 로그인하면 오가도 로그인이 유지된다. 막대의 "브라우저로 열기"와 시청 화면의 "브라우저에서 장작 넣기"는 기본 브라우저를 연다.
6. 서버에 닿지 않으면 안내와 "다시 시도"가 보이고, 다시 닿으면 목록이 돌아온다.
7. 제목·닉네임에 HTML을 넣어도 앱 화면에서 글자로 보인다(스크립트 실행 안 됨).
8. 원격 웹 화면에서 Tauri 명령을 부를 수 없다(capabilities에 원격 출처 없음).
9. Windows 설치 파일이 CI에서 만들어지고 설치·실행된다(사용자 Windows PC에서 확인, 없으면 빌드 성공까지만으로 하고 보류 표시).
10. `pnpm test`·`pnpm typecheck` 통과, PR 워크플로가 두 플랫폼 빌드 성공.
11. README에 데스크톱 앱 절(파일 링크, 지원 아키텍처, 로컬 실행, 서명 없음과 경고)이 있다.

## Out of Scope (Deferred)

- 다운로드 페이지(`/download`)와 Gatekeeper·SmartScreen 우회 자세한 안내 → `download-page`
- 자동 업데이트(Tauri updater, 서명 키 필요) → V2
- 앱 안 서버 주소 설정 → `custom-domain` 때 새 버전으로 대신
- Linux 빌드 → 의도 문서 지원 대상 아님
- 트레이·알림(라이브 시작 알림) → V2
- 썸네일 → 서버에 썸네일이 없음
- 코드 서명·공증 → 유료, 의도 문서 "하지 않는 것"
- 백엔드 배포를 `desktop/**` 변경에서 건너뛰는 경로 필터(`deploy.yml`) → 지금은 앱만 바뀐 푸시도 백엔드를 다시 배포한다(같은 코드라 무해). 필요하면 따로

## Risks

| 위험 | 영향 | 대응 |
|---|---|---|
| 앱 안 웹뷰에서 토스 결제창(팝업·새 창)이 막힘 | 중 | **해소(#117):** 앱 안에서 결제하지 않고 브라우저로 연다(결정 5) |
| 창이 하나라 방송(불 피우기) 중 다른 화면으로 가면 송출이 끊김 | 중 | 방송 중에 막대·`⌘[`·스와이프·링크로 떠나거나 창을 닫으려 하면 먼저 확인을 묻는다(방송 중이 아니면 묻지 않음). `⌘Q`로 앱을 끝낼 때는 묻지 않는다 |
| macOS 앱에서 불 피우기가 안 됨(카메라·마이크 선언이 빠짐) | 중 | 사용 설명과 entitlement 를 둘 다 넣는다(결정 6). CI 가 `.dmg` 안의 앱을 확인한다(`scripts/check-macos-media.sh`). 권한이 막히면 화면이 시스템 설정의 위치를, 기능이 없으면 새 버전과 "브라우저로 열기"를 안내한다 |
| 웹뷰 WebRTC·카메라 권한(라이브 시청) | 중 | 시청은 수신만이라 카메라 불필요. macOS WKWebView·WebView2 모두 WebRTC 지원. 안 되면 브라우저로 |
| 유니버설 macOS 빌드 시간·실패 | 낮 | 실패 시 arm64·x64 두 파일로 나누는 대안 |
| 서명 없는 앱 경고로 사용자가 못 엶 | 중 | ad-hoc 서명, README·다운로드 페이지 안내 |
| 서버 주소 변경(`custom-domain`) | 낮 | 빌드 변수 하나라 새 버전 배포로 해결 |

## Decisions (2026-11-22, 기본값으로 승인)

1. ~~웹 화면은 앱 안 새 창(`WebviewWindow`), 창마다 "브라우저로 열기".~~ → 2026-12-31 변경(#117): **웹 화면은 같은 창에서 이동**하고, "브라우저로 열기"는 "앱 목록으로" 막대 오른쪽에 둔다(데스크톱만). 가정 5.
2. **릴리스는 `desktop/**` 이 바뀐 `main` 푸시마다** 자동(`desktop-v0.1.<실행 번호>`, latest).
3. **macOS는 유니버설 `.dmg` 하나.**
4. **앱 상단 "로그인"·"회원가입" 버튼**(2026-11-22 #33 확인 중 사용자 요청, 방식 A. 회원가입은 같은 날 추가 요청): 웹 로그인·회원가입 화면(`/login`, `/signup`)을 앱 창에서 연다. 로그인 쿠키가 그 웹뷰에 남아 이후 시청·댓글 화면도 로그인된 채로 열린다. 앱 자체 로그인 폼·로그인 API·닉네임 표시(방식 B)는 하지 않는다 — 백엔드 변경이 필요하고 의도 문서 "하지 않는 것"과 부딪힌다. ~~앱 목록 화면은 로그인 여부를 모른다.~~
   - **2026-12-31 갱신(#170): 머리글이 실제 로그인 상태를 따른다.** 로그인했으면 "로그인"·"회원가입" 대신 "내 계정" 하나를 두고, 누르면 서버의 내 정보 화면(`/account`)을 연다(로그아웃도 그 화면의 웹 머리글에 있다). 닉네임은 여전히 보이지 않는다.
   - 확인 방법: Rust 명령 `check_login`(`login_state.rs`)이 웹뷰 쿠키 가운데 서버 주소에 맞는 것(도메인·경로·Secure, `cookie_scope.rs`)을 실어 `GET /api/login-status`(`SPEC-broadcast-api.md`)에 묻고, 화면에는 참·거짓만 돌려준다. 쿠키 값은 화면·로그에 넣지 않고 리다이렉트도 따라가지 않는다. 쿠키가 있는지로 판단하지 않는다: 로그아웃한 뒤에도 `JSESSIONID`는 남는다.
   - **2026-12-31 추가(#187): 로그아웃한 뒤 뒤로 가기(`⌘[`)로 옛 회원 화면이 보이지 않는다.** WebKit 은 `no-store` 화면도 메모리에 두었다가 서버에 묻지 않고 되살린다(bfcache). 서버의 공통 머리 조각(`fragments/layout.html`)이 떠날 때 화면을 가리고, 되살아날 때 CSRF 쿠키가 화면의 토큰과 다르면(로그인이 바뀜) 새로 고친다. "앱 목록으로" 막대는 가리지 않는다. 방송 중인 화면은 새로 고치지 않고 머리글만 가린다. 앱 코드는 바꾸지 않았다.
   - 확인하는 때: 앱을 열 때, 그리고 첫 화면이 다시 앞으로 오거나 보이거나 뒤로 가기로 되살아날 때(`login-state.ts`). 웹 화면이 같은 창을 쓰므로(#117) 막대로 돌아오면 앱 화면이 새로 열리며 확인한다. 확인하지 못하면(오프라인, 시간 초과) "로그인"·"회원가입"을 보이고 5·15·30·60초 간격으로 네 번까지만 다시 묻는다. 답을 받으면 멈춘다(계속 물으면 서버 세션이 끝나지 않는다). 목록은 기다리지 않는다.
   - 권한 `allow-check-login`은 `main` 창의 앱 로컬 화면에만 준다. 원격 웹 화면은 부를 수 없다(`command_permissions_test.rs`).
5. **데스크톱의 장작 넣기는 버튼만 브라우저로 연다**(2026-12-31, #117). 같은 창으로 바꾸면 토스 결제창이 다른 출처라 이동 규칙에 막힌다. 토스 출처를 앱에 허용하지 않고, 앱 표시가 데스크톱이면 금액 폼과 토스 스크립트 대신 그 방송을 기본 브라우저로 여는 "브라우저에서 장작 넣기" 버튼을 그린다. 후원 합계와 목록은 그대로 보인다. 브라우저의 로그인은 앱과 따로라 거기서 다시 로그인해야 할 수 있다. 휴대폰 앱은 지금처럼 후원 영역을 숨긴다(`SPEC-mobile-app.md` 결정 7).
6. **macOS 앱은 카메라·마이크를 선언한다**(2026-12-31, #184). 불 피우기도 같은 창에서 열리기 때문이다. 둘 다 있어야 한다: 사용 설명이 없으면 웹뷰에 `getUserMedia` 가 없고, 설명만 있고 entitlement 가 없으면 권한 창 없이 거절된다(릴리스 방식으로 서명한 앱에서 확인). 시청만 하는 iOS 앱은 선언하지 않는다(`SPEC-mobile-app.md` 가정 8). `pnpm tauri dev` 는 이 파일들을 읽지 않으므로 불 피우기는 빌드한 앱에서 확인한다. **앱 안의 확인은 macOS 권한 창 하나뿐이다:** Safari 와 달리 wry(0.57.3)는 권한 처리기가 없으면 웹뷰의 카메라·마이크 요청을 모두 허용하고, 이 앱은 처리기를 두지 않는다. 그래서 한 번 허용하면 우리 출처의 어느 화면이든 묻지 않고 카메라를 켤 수 있다(우리 화면의 XSS 포함). 이동 규칙(`nav_policy.rs`)이 웹뷰가 우리 출처를 벗어나지 못하게 막으므로 이 위험을 받아들인다.

## Open Questions

없음.
