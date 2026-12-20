# iOS 출시 기록

타닥 라이브 iOS 앱을 TestFlight와 App Store에 올린 절차와 결과를 적는 문서입니다. 다음에 같은 일을 할 사람이 순서대로 따라 할 수 있도록 화면 위치와 명령을 씁니다. 결정과 완료 기준은 [SPEC-ios-release.md](../../SPEC-ios-release.md), 작업 순서는 [tasks/plan-ios-release.md](../../tasks/plan-ios-release.md)에 있습니다.

**비밀 값은 적지 않습니다.** App Store Connect API 키, 심사용 계정 비밀번호가 여기에 해당합니다. 팀 ID는 비밀은 아니지만 저장소에 두지 않고 `APPLE_DEVELOPMENT_TEAM` 환경변수로만 넣습니다(스펙 가정 2).

## 진행 상황

목표일은 계획 당시(2026-12-11) 값이고, 지우지 않고 계획 대비 기록으로 둡니다. 12월 안의 최소 성공 기준은 **12/31까지 TestFlight 공개 링크**입니다(스펙 Success Criteria 3).

**일정 (12/18 기준):** 1단계가 5일 늦게 끝나 2~5단계의 목표일이 이미 지났거나 오늘입니다. 새 목표일은 #87을 시작할 때 다시 잡아 표에 `새 목표일` 열을 더해 적습니다. 베타 심사 소요 시간을 모르므로(보통 하루 안팎으로 알려짐) 12/31까지의 여유를 그 기준으로 판단합니다.

| 단계 | 이슈 | 목표일 | 상태 |
| --- | --- | --- | --- |
| 1. App ID·App Store Connect 앱 등록 | [#86](https://github.com/zoek1211/tadak-live/issues/86) | 12/13 | 완료(12/18, 5일 늦음: [번들 ID 문제](#겪은-문제-번들-id가-무료-개인-팀에-잡혀-있음)) |
| 2. 내부 TestFlight 첫 업로드 | [#87](https://github.com/zoek1211/tadak-live/issues/87) | 12/14 | 목표일 지남 |
| 3. 등록 정보·개인정보 라벨·스크린샷·심사 계정 | [#88](https://github.com/zoek1211/tadak-live/issues/88) | 12/17 | 목표일 지남 |
| 4. 다운로드 페이지 iPhone 링크 | [#89](https://github.com/zoek1211/tadak-live/issues/89) | 12/18 | 오늘이 목표일 |
| 5. 외부 베타 심사 제출 | [#90](https://github.com/zoek1211/tadak-live/issues/90) | 12/18 | 오늘이 목표일 |
| 6. 공개 링크·App Store 정식 심사 제출 | [#91](https://github.com/zoek1211/tadak-live/issues/91) | 12/20 | |
| 7. 반려 대응과 마무리 | [#92](https://github.com/zoek1211/tadak-live/issues/92) | 12/28 | |

## 1. 앱 등록 (#86, 2026-12-18)

### 결과

| 항목 | 값 | 바꿀 수 있나 |
| --- | --- | --- |
| 앱 이름 | 타닥 라이브 | 새 버전을 심사에 낼 때만 |
| 번들 ID | `im.zoek.tadaklive` | **첫 빌드를 올리기 전까지만** 앱 정보 화면에서 다른 등록된 번들 ID로 바꿀 수 있고, 빌드가 한 번 올라가면 고정됩니다(#87 첫 업로드 뒤 이 칸을 "아니요"로 바꿉니다) |
| SKU | `tadak-live-ios` | 아니요 |
| 기본 언어 | 한국어 | |
| 플랫폼 | iOS | |
| 서명 팀 | 유료 Apple Developer Program 팀(팀 ID는 환경변수로) | |

### 절차

1. **App ID 등록.** [developer.apple.com/account](https://developer.apple.com/account) → Certificates, IDs & Profiles → Identifiers → **+** → App IDs → App.
   - Description: `Tadak Live`(영문·숫자·공백만, `@ & * ' "` 같은 특수문자는 안 됨)
   - Bundle ID: Explicit, `im.zoek.tadaklive`
   - Capabilities: 체크하지 않음(푸시·로그인 연동을 쓰지 않음)
   - Continue → Register
2. **App Store Connect 앱 만들기.** [appstoreconnect.apple.com](https://appstoreconnect.apple.com) → 앱 → **+** → 신규 앱.
   - 플랫폼 iOS, 이름 `타닥 라이브`, 기본 언어 한국어, 번들 ID `im.zoek.tadaklive`, SKU `tadak-live-ios`, 사용자 액세스 전체
   - 개발자 사이트에서 방금 등록한 번들 ID가 목록에 없으면 몇 분 뒤 새로 고친다

### 겪은 문제: 번들 ID가 무료 개인 팀에 잡혀 있음

처음 정한 `im.zoek.tadak`을 유료 팀에서 등록하자 "An App ID with Identifier 'im.zoek.tadak' is not available"로 거절됐습니다.

- **원인:** 개발 빌드를 iPhone에 설치할 때 무료 개인 팀(Personal Team)으로 서명했고, Xcode 자동 서명이 그 번들 ID를 개인 팀에 등록해 두었습니다. 같은 Apple 계정이어도 팀이 다르면 다른 소유자이고, 번들 ID는 전 세계에서 한 팀만 가질 수 있습니다.
- **지울 수 없음:** 무료 개인 팀은 개발자 사이트에 관리 화면이 없어 그 등록을 지울 수 없습니다.
- **대응:** 새 번들 ID `im.zoek.tadaklive`를 유료 팀에 등록하고 저장소를 맞췄습니다([#138](https://github.com/zoek1211/tadak-live/pull/138)). `desktop/test/mobile-identifier.test.ts`가 번들 ID가 네 파일에서 같은지, Xcode 프로젝트에 팀 ID가 커밋되지 않았는지 봅니다.
- **교훈:** 스토어에 올릴 번들 ID로는 처음부터 유료 팀으로만 서명합니다. 다른 번들 ID로 시험하다가 개인 팀에 잡히면 그 ID도 같은 일을 겪습니다.

## 2. 내부 TestFlight 첫 업로드 (#87)

### 업로드할 때마다: 빌드 번호 올리기

App Store Connect는 같은 버전 안에서 빌드 번호가 겹치는 업로드를 거절합니다. **빌드하기 전에** `desktop/src-tauri/tauri.ios.conf.json`의 `bundle.iOS.bundleVersion`을 지난 업로드보다 1 올립니다(첫 업로드는 `1`). 버전(`version`, 지금 `1.0.0`)을 올렸을 때는 빌드 번호를 `1`부터 다시 써도 됩니다.

같은 값을 커밋된 생성 파일 `desktop/src-tauri/gen/apple/tadak-live-desktop_iOS/Info.plist`의 `CFBundleShortVersionString`·`CFBundleVersion`에도 맞춥니다. 빌드가 어차피 덮어쓰지만, 어긋난 채 두면 Xcode에서 바로 Archive할 때 옛 번호가 들어갑니다. `desktop/test/ios-release-settings.test.ts`가 둘이 같은지 봅니다.

순서는 번호 올리는 PR을 먼저 머지하고 → `main`에서 빌드·업로드하고 → 올린 커밋에 `ios-v<버전>-build<번호>` 태그(예: `ios-v1.0.0-build3`)를 붙여 푸시하는 것입니다. 태그가 있으면 스토어의 빌드가 어느 코드인지 바로 찾을 수 있습니다.

태그는 실제로 빌드한 커밋에 붙입니다. 빌드 2는 이 순서를 정하기 전에 PR 브랜치에서 빌드해서, `ios-v1.0.0-build2`는 `main`의 스쿼시 커밋이 아니라 빌드한 브랜치 커밋 `38462d2`에 붙어 있습니다(스쿼시 커밋은 내용이 같아도 SHA가 다릅니다). 빌드 3부터는 위 순서를 따릅니다.

| 값 | 파일 | Info.plist 키 | 첫 업로드 |
| --- | --- | --- | --- |
| 버전 | `tauri.ios.conf.json`의 `version` | `CFBundleShortVersionString` | `1.0.0` |
| 빌드 번호 | `tauri.ios.conf.json`의 `bundle.iOS.bundleVersion` | `CFBundleVersion` | `1` |
| 수출 규정 | `Info.ios.plist` | `ITSAppUsesNonExemptEncryption` | `false`(표준 HTTPS만 씀) |

세 값은 [#151](https://github.com/zoek1211/tadak-live/pull/151)에서 넣었고 `desktop/test/ios-release-settings.test.ts`가 빠지지 않았는지 봅니다. 빌드하면 Tauri가 `gen/apple/…/Info.plist`에 합쳐 씁니다.

<!-- #87에서 채운다: 빌드 전 확인(APPLE_DEVELOPMENT_TEAM 이 유료 팀 ID 인지, Xcode Signing & Capabilities 의 Team 이 유료 팀인지 — 1절 교훈), 빌드·업로드 명령, Apple 경고 메일과 대응, 첫 빌드 뒤 팀 ID가 적힌 파일 -->

## 3. 등록 정보·개인정보 라벨·스크린샷·심사 계정 (#88)

<!-- #88에서 채운다: 등록 정보 원문, 개인정보 라벨 답, 연령 등급 설문 답, 스크린샷 목록, 심사 메모 원문(비밀번호 제외, 차단 한계·이용 정지 계정 단위 포함) -->

## 4. 다운로드 페이지 iPhone 링크 (#89)

<!-- #89에서 채운다: 설정 chzzk.mobile.ios-url 을 넣는 곳과 값을 바꾸는 방법(TestFlight → App Store) -->

## 5. 제출 전 점검표와 외부 베타 심사 제출 (#90)

<!-- #90에서 채운다: 스펙 Boundaries의 점검표와 각 항목 결과, 외부 그룹 "공개 베타", 베타 심사 정보, 제출일 -->

## 6. 공개 링크와 App Store 정식 심사 제출 (#91)

<!-- #91에서 채운다: 베타 심사 결과, 공개 링크를 켠 날, 다른 기기 설치 확인, 정식 심사 제출일 -->

## 7. 심사 결과와 반려 대응 (#92)

<!-- #92에서 채운다: 심사 결과(통과 또는 반려 사유와 대응)를 시간순으로 -->
