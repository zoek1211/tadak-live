# Implementation Plan: ios-release

Source spec: `SPEC-ios-release.md`(2026-12-11 승인) · 모듈 지도: `CAPABILITY-MAP-mobile.md`(iOS 단계 표) · 의도: `docs/intent/mobile-release.md`

**상태: 계획(2026-12-11).** 작업은 GitHub Issues에서 관리한다. 부모 이슈 #85 아래 하위 이슈이고, 순서는 차단(blocked-by) 관계로 걸려 있다. 작업 내용·완료 조건은 각 이슈가 기준이다.

## Overview

이름 확보와 내부 TestFlight 업로드를 **일찍** 해서 서명·업로드 문제를 먼저 드러내고, 서버 모듈이 배포되면 내부 TestFlight 점검 → 정식 심사 → 수동 출시로 간다(외부 베타는 2026-12-31에 뺐다, 스펙 결정 5). 대부분 App Store Connect 화면에서 사용자가 직접 하는 일이다. 코드 작업은 Info.plist 설정과 다운로드 페이지 링크뿐이다.

## Architecture Decisions

- **1.0은 이 Mac에서 수동 빌드·업로드.** 절차는 `docs/release/ios.md`에 명령과 화면 위치 순서대로 기록하고, 비밀 값(API 키, 테스트 계정 비밀번호)은 적지 않는다.
- **다운로드 페이지 iPhone 링크는 설정 값 `chzzk.mobile.ios-url`.** 비어 있으면 지금 안내를 유지한다. App Store에 공개한 날 설정만 켠다.
- **심사 메모·등록 정보 원문은 `docs/release/ios.md`에 둔다.** 반려되면 무엇을 바꿨는지 추적하기 위해서다.

## Task List

| 순서 | 이슈 | 작업 | 먼저 끝나야 하는 작업 | 목표일 |
|---|---|---|---|---|
| 1 | #86 | App Store Connect 앱 등록과 이름 확보 | — | 12/13 |
| 2 | #87 | 내부 TestFlight 첫 업로드 | 1, `mobile-app` #54 | 12/14 |
| 3 | #88 | 등록 정보·개인정보 라벨·스크린샷·심사 계정 준비 | 2 | 12/17 |
| 4 | #89 | 다운로드 페이지 iPhone 링크(설정 값) | `android-apk` #75 | 12/18 |
| 5 | #90 | 제출 전 점검(내부 TestFlight) | 2, 3, `legal-pages` #64, `account-deletion` #70, `ugc-moderation` #84, `mobile-app` #59 | 12/18 |
| 6 | #91 | App Store 정식 심사 제출과 출시 | 5(링크를 켤 때는 4도) | 점검 통과 뒤 |
| — | | **Checkpoint:** 정식 심사 결과 | | 제출 뒤 |
| 7 | #92 | 반려 대응과 마무리 | 6 | 12/28 |
| — | | **Checkpoint 완료:** Success Criteria 1~7, 사용자 검토 후 Status implemented | | 12/28 |

모든 작업 라벨은 `ready-for-human`(App Store Connect·Xcode 작업은 사용자가 직접, 에이전트는 절차 안내·문서·코드 리뷰).

### 1. App Store Connect 앱 등록과 이름 확보
- Certificates, Identifiers & Profiles에 App ID `im.zoek.tadaklive` 등록(2026-12-18에 `im.zoek.tadak`에서 바꿈) → App Store Connect에서 새 앱(번들 ID, 이름 "타닥 라이브", 기본 언어 한국어, SKU). 이름이 이미 쓰이면 대체 이름.
- 결과를 `docs/release/ios.md`에 기록(이름, 앱 ID, 날짜).

### 2. 내부 TestFlight 첫 업로드
- `tauri.ios.conf.json` 버전 1.0.0·빌드 번호, `Info.plist`에 `ITSAppUsesNonExemptEncryption=false`, `APPLE_DEVELOPMENT_TEAM`으로 서명, `pnpm tauri ios build --export-method app-store-connect`, Transporter 또는 `xcrun altool`로 업로드, 내부 그룹에 배포해 iPhone에 설치.
- Apple 경고 메일(개인정보 매니페스트 등)을 확인하고 필요하면 `gen/apple`에 추가.
- 절차를 `docs/release/ios.md`에 기록.

### 3. 등록 정보·개인정보 라벨·스크린샷·심사 계정 준비
- 스펙 가정 5(등록 정보), 6(개인정보 라벨, 처리방침과 대조), 9(공개 서버에 `appreview` 계정과 콘텐츠), 10(심사 메모 원문, 비밀번호 제외), 11(6.9인치 스크린샷 3~5장), 연령 등급 설문.

### 4. 다운로드 페이지 iPhone 링크
- 테스트 먼저: 설정이 있으면 iPhone 안내에 링크, 비어 있으면 지금 안내. `android-apk`의 다운로드 카드 작업과 같은 템플릿이라 그 뒤에 한다.
- Files: `download/…`(설정 바인딩), `templates/download/index.html`, `application.properties`, `DownloadPageWebTest.java`

### 5. 제출 전 점검(내부 TestFlight)
- 제출 전 점검표(`docs/release/ios.md`): 테스트 계정 로그인, 신고·차단, 탈퇴 위치, 처리방침·지원·약관 URL, 후원이 앱에 없음, 카메라·마이크 권한은 불 피우기와 영상 찍기에서만 물음, 불 피우기가 됨, 최신 빌드가 `mobile-app` 확인 항목 통과.
- 심사에 낼 빌드를 내부 TestFlight로 설치해 확인하고 결과를 #90에 남긴다. 외부 그룹은 만들지 않는다.

### 6. App Store 정식 심사 제출과 출시
- 등록 정보·스크린샷·심사 메모 확인 후 제출(사용자 확인 뒤). 출시 방식은 수동.
- 승인 → 공개 서버 확인 → 출시 버튼 → `chzzk.mobile.ios-url` 배포 설정에 App Store 링크 → `/download` 확인.

### 7. 반려 대응과 마무리
- 반려되면 사유를 이 이슈에 옮겨 적고 대응(4.2는 `SPEC-mobile-app.md` 결정 6).
- README에 iOS 배포 요약과 비용(연 99달러), `docs/release/ios.md` 완성.

## 병렬 가능

- 1은 오늘 바로, 3은 2 뒤 서버 모듈 작업과 동시에.
- 4는 코드 작업이라 다른 작업과 무관하게 할 수 있지만 `android-apk` 다운로드 카드 뒤에 한다(같은 템플릿).

## Risks and Mitigations

| Risk | Impact | Mitigation |
|------|--------|------------|
| 서명·업로드 오류 | Medium | 2번을 12/14에 해서 일찍 발견 |
| 정식 심사 반려 또는 지연 | High | 5번 점검표로 미리 거르고, 반려 사유를 기록한 뒤 고쳐서 재제출 |
| 앞 모듈 하나라도 늦어 5번 제출이 밀림 | High | 5번의 차단 관계로 바로 보임. 가장 늦은 모듈에 도움을 집중 |
