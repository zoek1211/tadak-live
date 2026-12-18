# Implementation Plan: mobile-app

Source spec: `SPEC-mobile-app.md`(2026-12-11 승인) · 모듈 지도: `CAPABILITY-MAP-mobile.md` · 의도: `docs/intent/mobile-release.md`

**상태: 계획(2026-12-11).** 작업은 GitHub Issues에서 관리한다. 부모 이슈 #53 아래 하위 이슈이고, 순서는 차단(blocked-by) 관계로 걸려 있다. 작업 내용·완료 조건은 각 이슈가 기준이다.

## Overview

모바일 대상을 만들어 시뮬레이터에서 띄우는 것부터 시작하고, **가장 불확실한 부분(iOS에서 웹 화면 → 앱 복귀, User-Agent, WebRTC)을 탐색으로 먼저 확인**한다. 그 결과를 스펙에 반영한 뒤 앱 코드(플랫폼 분기·폰 화면)와 서버 코드(앱 표시 처리)를 나란히 진행하고, 수동 확인으로 닫는다. TS·Java 로직은 테스트를 먼저 쓴다.

**목표 날짜:** 12월 17일까지 이 모듈을 끝낸다. `ios-release`가 서버 모듈 배포 → TestFlight → 심사(반려 한 번 여유)를 31일 전에 끝내려면 이 날짜가 필요하다.

## Architecture Decisions

- **플랫폼 판단은 `platform.ts` 한 곳.** `tauri-plugin-os`의 `platform()` 결과를 `desktop | ios | android`로 줄인다. 다른 모듈은 이 값을 주입받는다(테스트에서 바꿔 넣기 위해).
- **`WindowApi`에 `navigate(url)`를 더한다.** 모바일 경로는 `window.location.assign`. 데스크톱 경로는 그대로라 기존 테스트가 회귀 확인 역할을 한다.
- **서버의 앱 표시는 요청 단위 화면 모델 값.** `@ControllerAdvice`가 User-Agent에서 앱 표시(`TadakLiveApp (ios)`·`TadakLiveApp (android)`, 정규식 `TadakLiveApp \((ios|android)\)`, 기준은 스펙 가정 9)를 읽어 `appClient`(`null | "ios" | "android"`)를 모델에 넣는다. 템플릿만 이 값을 본다. 보안 결정(`SecurityConfig`)에는 쓰지 않는다.

## Task List

| 순서 | 이슈 | 작업 | 먼저 끝나야 하는 작업 | 목표일 |
|---|---|---|---|---|
| 1 | #54 | 모바일 대상 생성과 시뮬레이터 첫 실행 | — | 12/12 |
| 2 | #55 | 탐색: 웹 화면 이동·복귀, User-Agent, WebRTC | 1 | 12/13 |
| — | | **Checkpoint 탐색:** 결과를 스펙 Risks·Decisions에 반영, 사용자 확인 | | 12/13 |
| 3 | #56 | 플랫폼 분기: 모바일은 같은 창 이동 | 2 | 12/14 |
| 4 | #57 | 폰 화면 CSS와 safe-area | 1 | 12/15 |
| 5 | #58 | 서버: 앱 표시 읽기, 후원 숨김, iOS "앱 목록으로" 막대 | 2 | 12/15 |
| 6 | #59 | README 모바일 절과 수동 확인 | 3, 4, 5(배포 후) | 12/17 |
| — | | **Checkpoint 완료:** Success Criteria 1~11, 사용자 검토 후 Status implemented | | 12/17 |

### 1. 모바일 대상 생성과 시뮬레이터 첫 실행

- Acceptance: `gen/android`·`gen/apple`이 생기고, 모바일 식별자 `im.zoek.tadak`(2026-12-18에 `im.zoek.tadaklive`로 바뀜, `SPEC-mobile-app.md` 결정 3), 아이콘 적용, capabilities가 데스크톱·모바일로 나뉜다. iOS 시뮬레이터와 Android 에뮬레이터에서 방송 목록이 보인다. 카메라·마이크 권한 선언이 없다.
- Verify: `pnpm tauri ios dev`, `pnpm tauri android dev`, `pnpm tauri build`(데스크톱 회귀), `Info.plist`·`AndroidManifest.xml` 확인
- Files: `src-tauri/tauri.ios.conf.json`, `src-tauri/tauri.android.conf.json`, `src-tauri/capabilities/*.json`, `src-tauri/gen/**`(생성물)
- 사용자 몫: Xcode·Android Studio·SDK·NDK 설치, Rust 모바일 대상 추가

### 2. 탐색: 웹 화면 이동·복귀, User-Agent, WebRTC

- 버리는 코드로 확인한다(브랜치에서만, 병합하지 않음).
- 확인할 것: ① 메인 웹뷰를 `https://tadak.zoek.im/login`으로 이동한 뒤 쿠키가 유지되는가 ② iOS에서 원격 페이지 → 앱 로컬 주소(`tauri://localhost`)로 돌아갈 수 있는가, 안 되면 `history.back()` ③ Android 뒤로 가기 버튼 동작 ④ 플랫폼 설정의 `userAgent`가 서버 요청에 실리는가 ⑤ 라이브 시청 화면에서 WebRTC 영상이 나오는가(iOS는 iPhone 실기기, Android는 에뮬레이터) ⑥ `userAgent` 설정이 기본 UA를 바꾸는지 덧붙이는지, 기본 UA 전체를 얻는 방법 ⑦ 막다른 화면: 서버에 닿지 않을 때, 다른 도메인 링크, 404 화면에서 iOS 앱으로 돌아올 수 있는가 ⑧ Rust 탐색 가로채기로 다른 도메인을 브라우저로 돌릴 수 있는가
- Acceptance: 여덟 항목(①~⑧) 결과와 선택한 복귀 방식을 스펙에 적는다. 복귀가 안 되면 Risks의 대안 중 하나를 사용자와 정한다.

### 3. 플랫폼 분기: 모바일은 같은 창 이동

- Acceptance: 모바일이면 `openInApp`이 `navigate`를 부르고 새 창을 만들지 않는다. 데스크톱 동작과 기존 테스트는 그대로다. `tauri-plugin-os`가 JS·Rust 양쪽에 등록되고 capabilities에 `os:default`가 들어간다.
- Verify: `pnpm test`, `pnpm typecheck`, 시뮬레이터에서 로그인 → 시청 화면 이동
- 함께: 웹 화면으로 이동하기 전에 서버 연결을 확인하고(닿지 않으면 앱 화면 안내), Rust 탐색 가로채기로 허용 출처(서버 주소 + 앱 로컬 출처 `tauri://localhost`·`http://tauri.localhost`, 디버그 빌드에서만 `http://localhost:1420`) 밖 주소는 기본 브라우저로 연다.
- Files: `src/platform.ts`(새로), `src/web.ts`, `test/web.test.ts`, `src-tauri/src/lib.rs`, `src-tauri/Cargo.toml`·`package.json`

### 4. 폰 화면 CSS와 safe-area

- Acceptance: 360~430px 너비에서 가로 스크롤이 없고, 카드가 한 줄에 하나씩 쌓인다. 플레이어가 화면 너비에 맞는다. 노치·홈 바에 내용이 가려지지 않는다. 데스크톱 화면은 그대로다.
- Verify: iPhone·Android 시뮬레이터 화면 확인, 데스크톱 `pnpm tauri dev` 확인
- Files: `src/styles.css`, `index.html`(viewport에 `viewport-fit=cover`)

### 5. 서버: 앱 표시 읽기, 후원 숨김, iOS "앱 목록으로" 막대

- Acceptance: User-Agent에 앱 표시가 있으면 시청 화면에 후원 영역이 없고, 일반 브라우저에서는 그대로 있다. `ios`일 때만 "앱 목록으로" 막대가 보인다(링크 방식은 2번 탐색 결과를 따름).
- Verify: `./gradlew test`(MockMvc: User-Agent 세 가지 — 없음·ios·android)
- 함께: 404·403·500을 같은 레이아웃의 `templates/error.html`로 그려 iOS 막대가 오류 화면에도 보이게 한다(403은 보안 필터 단계라 따로 테스트). 앱 표시로 `live/watch.html`·`broadcasts/detail.html`을 요청하면 후원 영역이 없다는 테스트.
- Files: 새 advice(예: `AppClientAdvice.java`)와 테스트, `templates/live/watch.html`, `templates/broadcasts/detail.html`, `fragments/layout.html`(막대), `templates/error.html`(새로)

### 6. README 모바일 절과 수동 확인

- Acceptance: README에 모바일 개발 실행 방법(준비물, `ios dev`·`android dev`)이 있고, 설계 문서 링크 목록에 `SPEC-mobile-app.md`·`CAPABILITY-MAP-mobile.md`가 있다. 5번이 공개 서버에 배포된 뒤 Success Criteria 3~11을 iOS 시뮬레이터·iPhone 실기기·Android 에뮬레이터에서 확인하고 결과를 이슈에 남긴다.
- Files: `README.md`

#57만 `ready-for-agent`(CSS는 에이전트가 구현). 나머지는 `ready-for-human`(사용자가 직접 구현, 에이전트는 힌트·리뷰). 2026-12-11 나눔.

## 병렬 가능

- 2번이 끝나면 3·4번(앱)과 5번(서버)은 서로 다른 파일이라 동시에 할 수 있다. 4번은 1번만 끝나면 시작해도 된다.
- 지도의 서버 모듈(`legal-pages`, `account-deletion`, `ugc-moderation`)도 이 모듈과 동시에 진행한다. 5번과 같은 템플릿을 건드릴 수 있으니 병합 순서를 조심한다.

## Risks and Mitigations

| Risk | Impact | Mitigation |
|------|--------|------------|
| 모바일 빌드 환경 구축이 하루를 넘김 | High | 1번에서 iOS·Android 중 먼저 되는 쪽으로 2번 탐색을 시작한다. 일정의 중심인 iOS를 우선 |
| iOS 복귀가 웹 쪽 방법으로 안 됨 | High | 2번 Checkpoint에서 대안 결정. 네이티브 버튼이 필요하면 목표일을 다시 잡는다 |
| 5번 템플릿 변경이 서버 모듈 작업과 충돌 | Medium | 작은 PR로 먼저 병합 |
| TestFlight 외부 베타 심사가 서버 모듈 지연이나 UGC 요건으로 늦어짐 | High | 지도 일정: 내부 TestFlight를 심사 없이 먼저 올리고, 서버 모듈 마지막 배포(12/17)와 베타 심사 제출(12/18) 사이에 하루 여유 |
| App Store 4.2 반려 | High | 스펙 결정 6: 12월은 TestFlight로 충족, 1월에 댓글 읽기 앱 화면으로 보강 |
| Android 실기기가 없어 WebRTC·뒤로 가기를 에뮬레이터로만 확인 | Medium | 에뮬레이터 결과로 판단하고 "브라우저로 열기"를 우회로로 둔다. iOS는 iPhone 실기기로 확인 |
