# iOS 출시 기록

타닥 라이브 iOS 앱을 TestFlight와 App Store에 올린 절차와 결과를 적는 문서입니다. 다음에 같은 일을 할 사람이 순서대로 따라 할 수 있도록 화면 위치와 명령을 씁니다. 결정과 완료 기준은 [SPEC-ios-release.md](../../SPEC-ios-release.md), 작업 순서는 [tasks/plan-ios-release.md](../../tasks/plan-ios-release.md)에 있습니다.

**비밀 값은 적지 않습니다.** App Store Connect API 키, 심사용 계정 비밀번호가 여기에 해당합니다. 팀 ID는 비밀은 아니지만 저장소에 두지 않고 `APPLE_DEVELOPMENT_TEAM` 환경변수로만 넣습니다(스펙 가정 2).

## 진행 상황

목표일은 계획 당시(2026-12-11) 값이고, 지우지 않고 계획 대비 기록으로 둡니다. 처음의 최소 기준이던 "12/31까지 TestFlight 공개 링크"는 2026-12-31에 내려놓았고, 지금 목표는 **App Store 공개**입니다(스펙 결정 5).

**2026-12-31 변경:** 외부 베타를 건너뜁니다. 5단계는 내부 TestFlight 점검, 6단계는 정식 심사 제출과 출시로 바뀌었고, 아래 표의 5·6단계 날짜는 바뀌기 전 계획입니다.

**일정 (12/20 기준, 변경 전):** 1단계가 5일, 2단계가 6일 늦게 끝나 3~6단계의 목표일을 `새 목표일`로 다시 잡았습니다. 베타 심사가 하루 안팎 걸린다고 보고, 반려가 한 번 나도 12/31 전에 다시 낼 수 있게 외부 베타 제출(5단계)을 12/23에 둡니다.

| 단계 | 이슈 | 목표일 | 새 목표일 | 상태 |
| --- | --- | --- | --- | --- |
| 1. App ID·App Store Connect 앱 등록 | [#86](https://github.com/zoek1211/tadak-live/issues/86) | 12/13 | | 완료(12/18, 5일 늦음: [번들 ID 문제](#겪은-문제-번들-id가-무료-개인-팀에-잡혀-있음)) |
| 2. 내부 TestFlight 첫 업로드 | [#87](https://github.com/zoek1211/tadak-live/issues/87) | 12/14 | | 완료(12/20, 6일 늦음: [로그인·아이콘 문제](#겪은-문제)) |
| 3. 등록 정보·개인정보 라벨·스크린샷·심사 계정 | [#88](https://github.com/zoek1211/tadak-live/issues/88) | 12/17 | 12/22 | 완료(1/2) |
| 4. 다운로드 페이지 iPhone 링크 | [#89](https://github.com/zoek1211/tadak-live/issues/89) | 12/18 | 12/22 | 완료(1/1, #204). 링크는 출시한 날 켠다 |
| 5. 제출 전 점검 | [#90](https://github.com/zoek1211/tadak-live/issues/90) | 12/18 | 12/23 | 빌드 5 업로드(1/1, `ios-v1.0.0-build5`). iPhone 확인(1/2) |
| 6. App Store 정식 심사 제출·출시 | [#91](https://github.com/zoek1211/tadak-live/issues/91) | 12/20 | 12/26 | 제출(1/2, 빌드 5). 심사 기다리는 중 |
| 7. 반려 대응과 마무리 | [#92](https://github.com/zoek1211/tadak-live/issues/92) | 12/28 | 12/31 | |

## 1. 앱 등록 (#86, 2026-12-18)

### 결과

| 항목 | 값 | 바꿀 수 있나 |
| --- | --- | --- |
| 앱 이름 | 타닥 라이브 | 새 버전을 심사에 낼 때만 |
| 번들 ID | `im.zoek.tadaklive` | 아니요(첫 빌드를 올리기 전까지만 바꿀 수 있었고, 12/20 첫 업로드로 고정됨) |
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

## 2. 내부 TestFlight 첫 업로드 (#87, 2026-12-20)

### 결과

빌드 `1.0.0 (1)`을 올려 내부 테스트 그룹으로 iPhone에 설치·실행했습니다. 업로드 뒤 Apple 경고 메일(개인정보 매니페스트 ITMS-91053 등)은 오지 않았습니다.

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

### 준비: App Store Connect API 키 (한 번만)

빌드의 내보내기 단계와 업로드는 Apple 계정 인증이 필요합니다. Xcode 계정 로그인 대신 **API 키**를 씁니다(로그인이 막혔던 이유는 아래 [겪은 문제](#겪은-문제)).

1. [appstoreconnect.apple.com](https://appstoreconnect.apple.com) → 사용자 및 액세스 → **통합** 탭 → App Store Connect API → **팀 키** → 키 생성. 이름은 아무거나, 액세스는 **관리**. 내보내기가 배포 인증서와 App Store 프로필을 자동으로 만들 때 이 권한으로 성공했습니다. 더 좁은 권한(App Manager에 "인증서, 식별자 및 프로필 접근")으로도 될 수 있지만 시험하지 않았습니다. 이 키는 새면 계정 전체를 쓸 수 있으므로 권한을 줄이려면 줄인 뒤 빌드·업로드가 되는지 먼저 확인합니다.
2. `.p8` 파일을 받습니다. **한 번만 받을 수 있습니다.** 잃어버리면 그 키를 폐기하고 새로 만듭니다.
3. 키 파일을 정해진 폴더에 둡니다. `altool`은 이 폴더에서 키를 찾습니다.

   ```sh
   # altool 이 키를 찾는 기본 위치. 저장소 안에는 절대 두지 않는다
   mkdir -p ~/.appstoreconnect/private_keys
   mv ~/Downloads/AuthKey_<키 ID>.p8 ~/.appstoreconnect/private_keys/
   # 키는 비밀번호와 같다: 나만 읽을 수 있게
   chmod 600 ~/.appstoreconnect/private_keys/AuthKey_<키 ID>.p8
   ```

4. 같은 화면의 **Issuer ID**와 키의 **키 ID**를 메모해 둡니다. 둘 다 이슈·PR·이 문서에 적지 않습니다.

### 빌드

빌드 번호를 올린 뒤(위 표) 실행합니다. **이 절의 명령은 모두 `desktop/` 폴더에서 실행합니다.** git 경로도 현재 폴더 기준이라 다른 폴더에서는 경로가 맞지 않습니다.

```sh
cd desktop
# 팀 ID 는 저장소에 두지 않고 환경변수로만 넣는다(스펙 가정 2). 반드시 유료 팀 ID(1절 교훈)
export APPLE_DEVELOPMENT_TEAM=<유료 팀 ID>
# Tauri 가 내보내기(xcodebuild -exportArchive)에 넘기는 API 키 인증 값
export APPLE_API_ISSUER=<Issuer ID>
export APPLE_API_KEY=<키 ID>
export APPLE_API_KEY_PATH=~/.appstoreconnect/private_keys/AuthKey_<키 ID>.p8
# App Store 용 서명으로 내보낸다(프로필은 자동으로 만들어짐)
pnpm tauri ios build --export-method app-store-connect
```

결과물은 `src-tauri/gen/apple/build/arm64/Tadak Live.ipa`입니다.

**빌드 뒤 `git status`:** Tauri가 `src-tauri/gen/apple/tadak-live-desktop.xcodeproj/project.pbxproj`에 `DEVELOPMENT_TEAM = "<팀 ID>";` 두 줄을 적습니다. 팀 ID가 적히는 곳은 이 파일뿐이고 `project.yml`에는 적히지 않습니다(첫 빌드에서 확인). 이 두 줄은 커밋하지 않고 되돌립니다. 그 밖의 파일이 바뀌었다면 README 모바일 절의 "스킴은 `project.yml`에서만 바꾼다" 규칙이 깨진 것입니다.

```sh
# 팀 ID 가 적힌 줄만 바뀌었는지 확인한 뒤 되돌린다
git restore src-tauri/gen/apple/tadak-live-desktop.xcodeproj/project.pbxproj
```

### 업로드

```sh
# 키 파일은 ~/.appstoreconnect/private_keys/ 에서 키 ID 로 찾는다
xcrun altool --upload-app --type ios \
  --file "src-tauri/gen/apple/build/arm64/Tadak Live.ipa" \
  --apiKey <키 ID> --apiIssuer <Issuer ID>
```

- `UPLOAD SUCCEEDED`가 나오면 성공입니다. 그 위에 빨간 `CDUploaderStateInfoResumeFilePath` ERROR가 찍혀도 이어 올리기용 임시 파일 이야기라 무시해도 됩니다.
- Transporter 앱으로 ipa를 끌어다 올려도 됩니다.

### TestFlight 내부 테스트

1. App Store Connect → 앱 → **TestFlight** 탭. 빌드가 "처리 중"에서 끝날 때까지 기다립니다(처리가 끝나면 메일이 옵니다).
2. 수출 규정 질문은 나오지 않습니다. `Info.ios.plist`의 `ITSAppUsesNonExemptEncryption=false` 덕분입니다. 이 값이 없으면 업로드마다 물어보고 답할 때까지 테스트를 못 합니다.
3. 내부 테스트 → **+** 로 그룹을 만들고 내 계정을 테스터로, 빌드를 그룹에 넣습니다.
4. iPhone에서 TestFlight 앱을 받고 초대를 수락해 설치·실행합니다.
5. Apple 경고 메일(예: ITMS-91053 개인정보 매니페스트의 API 사용 이유 누락)이 왔는지 봅니다. 오면 `gen/apple`에 `PrivacyInfo.xcprivacy`를 더해 대응합니다.

### 겪은 문제

**내보내기 실패 "No Accounts":** 보관(archive)은 성공했는데 내보내기에서 `No Accounts` / `No profiles for 'im.zoek.tadaklive' were found`로 실패했습니다.

- **원인:** App Store용 서명 프로필은 내보낼 때 Apple 계정으로 만들어 받습니다. Xcode → Settings → Accounts에 로그인된 계정이 없었습니다.
- **로그인도 막힘:** Xcode 계정 추가가 Continue에서 넘어가지 않았습니다. Xcode를 끄고 `killall akd`(Apple 계정 인증 프로세스)를 실행한 뒤 다시 시도해도 이번에는 풀리지 않았습니다.
- **대응:** App Store Connect API 키로 인증했습니다(위 [준비](#준비-app-store-connect-api-키-한-번만)). Tauri CLI가 `APPLE_API_*` 환경변수를 내보내기 단계에 넘겨 주므로 Xcode 로그인이 필요 없습니다.

**업로드 거절 90717 "알파 채널이 있는 아이콘":** App Store는 앱 아이콘에 투명도(알파 채널)가 있으면 거절합니다. 아이콘을 알파 없는 꽉 찬 판으로 바꿨고([#153](https://github.com/zoek1211/tadak-live/pull/153)), `desktop/test/ios-app-icon.test.ts`가 다시 생기지 않게 봅니다. 거절된 업로드는 빌드 번호를 쓰지 않으므로 같은 번호로 다시 올렸습니다.

진짜 보증은 테스트입니다. `ios-app-icon.test.ts`는 거절 원인인 1024×1024 App Store 아이콘을 포함해 `AppIcon.appiconset`의 PNG 전부를 봅니다. 1024 아이콘은 ipa 안에서 낱개 파일이 아니라 `Assets.car`에 묶여 들어가므로 ipa에서 직접 볼 수 없습니다. 아래 명령은 같은 원본에서 만든 작은 아이콘으로 하는 **빠른 확인**입니다.

```sh
# desktop/ 에서. 매번 빈 임시 폴더에 풀어야 예전 ipa 의 파일을 잘못 검사하지 않는다
d=$(mktemp -d)
unzip -q "src-tauri/gen/apple/build/arm64/Tadak Live.ipa" -d "$d"
sips -g hasAlpha "$d"/Payload/*.app/AppIcon60x60@2x.png   # hasAlpha: no 여야 한다
```

## 3. 등록 정보·개인정보 라벨·스크린샷·심사 계정 (#88)

> **상태: App Store Connect에 입력함(2027-01-01), 2027-01-02 제출.** 실제로 넣은 값과 다르면 이 절을 고친다.

### 넣기 전에 확인할 것

iPhone 앱의 송출(불 피우기)을 1.0에 넣고 iPad는 지원하지 않기로 했다(2026-12-31). 아래는 그 빌드를 iPhone에 설치해 확인한다.

- [x] **불 피우기.** 권한 창이 뜨고, 다른 기기에서 Wi-Fi와 이동통신 모두 영상·소리가 나온다. 방송 중 스와이프·당기기로 끊기지 않고, 링크를 누르면 먼저 묻는다.
- [x] **다른 앱에 다녀오기.** 방송 중 잠깐 나갔다 와도 영상이 다시 나온다.
- [x] **영상 올리기의 "비디오 찍기".** 눌러도 앱이 꺼지지 않는다.
- [x] **신고·차단.** iPhone 앱의 웹 화면에서 된다(`SPEC-ugc-moderation.md` 완료 기준 8번).

**결과(2027-01-01):** 사용자가 TestFlight로 설치한 1.0.0 (3)에서 네 항목을 모두 확인했다. 기기는 iPhone 17, iOS 27.3.1. 빌드한 커밋은 태그 `ios-v1.0.0-build3`(`e821d6c`)이다.

### 등록 정보

| 항목 | 값 |
|---|---|
| 이름 | 타닥 라이브 |
| 부제(30자 이내) | 모닥불처럼 둘러앉아 보는 라이브 |
| 카테고리 | 엔터테인먼트(보조: 소셜 네트워킹) |
| 가격·국가 | 무료, 대한민국 |
| 키워드 | `라이브,방송,모닥불,불멍,스트리밍,다시보기,캠핑,댓글,실시간` |
| 지원 URL | `https://tadak.zoek.im/support` |
| 개인정보 처리방침 URL | `https://tadak.zoek.im/privacy` |
| 저작권 | 2027 zoek1211 |
| 제3자 콘텐츠 | 있음(회원이 올린 영상·댓글) |
| 출시 방식 | 수동으로 출시 |

**설명**

```text
타닥 라이브는 모닥불 앞에 둘러앉듯 편하게 함께하는 라이브 방송 앱입니다.

■ 지금 타는 불 보기
진행 중인 라이브를 목록에서 골라 바로 볼 수 있어요.

■ 불 피우기
iPhone 하나로 라이브 방송을 시작할 수 있어요.

■ 다시 보기
회원이 올린 영상을 원하는 때에 볼 수 있어요.

■ 댓글로 이야기하기
로그인하면 라이브와 다시 보기에 댓글을 남길 수 있어요.

■ 편안하게 쓰기 위한 기능
부적절한 방송, 댓글, 회원을 신고할 수 있고, 보고 싶지 않은 회원은 차단할 수 있어요. 신고는 운영자가 24시간 안에 확인합니다.

방송과 다시 보기는 로그인하지 않아도 볼 수 있어요. 불 피우기와 댓글은 로그인이 필요합니다.

문의: support@zoek.im
```

첫 버전이라 "이 버전의 새로운 기능"은 적지 않는다.

### 개인정보 라벨

- **데이터를 수집하나요?** 예
- **추적에 쓰나요?** 아니요. 광고·분석 도구가 없다(처리방침 2절).

아래는 모두 **사용자와 연결됨: 예, 추적: 아니요, 목적: 앱 기능**으로 답한다.

| App Store Connect 항목 | 실제 데이터 |
|---|---|
| 연락처 정보 → 이름 | 닉네임. 실명은 아니지만 다른 회원에게 보이는 이름이라 넣는다 |
| 식별자 → 사용자 ID | 로그인 아이디, 회원 번호 |
| 사용자 콘텐츠 → 사진 또는 비디오 | 회원이 올린 다시 보기 영상 |
| 사용자 콘텐츠 → 기타 사용자 콘텐츠 | 댓글, 방송 제목, 신고 사유·설명 |
| 기타 데이터 → 기타 데이터 유형 | 차단한 회원 목록, 이용 정지 시각 |

수집하지 않는다고 답하는 것과 근거:

- **구매 내역·결제 정보:** iPhone 앱에서는 후원 화면을 그리지 않는다. 처리방침의 후원 항목은 웹과 데스크톱 앱에 해당한다.
- **오디오 데이터:** iPhone 앱에서 송출하지만 라이브 영상·음성은 시청자 기기로 바로 전달되고 서버에 저장하지 않는다(처리방침 1절). Apple은 실시간 요청을 처리하는 동안보다 오래 보관할 때를 "수집"으로 본다. 올린 영상에 든 소리는 "사진 또는 비디오"로 답한다.
- **위치, 연락처, 검색 기록, 사용 데이터, 진단:** 모으는 코드가 없다.
- **IP 주소:** 라이브 연결 때 Google STUN과 Cloudflare TURN에 전달되지만 우리 서버에 기록으로 모으지 않는다. 처리방침 5·6절에 적혀 있다. 라벨에는 IP 항목이 따로 없다.

### 연령 등급 설문

설문 문구는 바뀔 수 있으니 화면의 질문을 읽고 아래 사실에 맞게 답한다. 등급은 답에 따라 자동으로 정해진다.

| 질문 주제 | 답 | 근거 |
|---|---|---|
| 사용자 생성 콘텐츠 | 예 | 라이브, 다시 보기, 댓글 |
| 소셜 미디어 | 예 | 회원끼리 영상과 댓글을 나눈다 |
| 메시지·채팅 | 댓글을 포함하는 질문이면 예 | 공개 댓글이 있고 1:1 메시지는 없다 |
| 제한 없는 웹 접근 | 아니요 | 주소창이 없고 외부 링크는 Safari로 연다 |
| 광고 | 아니요 | |
| 도박·경품, 유료 뽑기 | 아니요 | |
| 보호자 통제·나이 확인 기능 | 아니요 | 만들지 않았다 |
| 폭력·성적 내용·약물·욕설 등 | 운영자가 넣은 것은 없음 | 회원 콘텐츠는 약관으로 금지하고 신고·금지어로 거른다. 질문이 회원 콘텐츠까지 묻는다면 "드묾"으로 답한다 |

**나온 등급(2027-01-01):** 13+, 대한민국 15+.

### 스크린샷

iPhone 전용이라 iPad 스크린샷은 없다. **두 크기를 모두 올린다:** 1206 × 2622(iPhone Pro 시뮬레이터, medium display 칸)와 1320 × 2868(iPhone Pro Max 시뮬레이터, large display 칸). 2027-01-01에 본 App Store Connect의 Media Manager는 medium 칸을 Required로 표시했지만, [Apple 규격 문서](https://developer.apple.com/help/app-store-connect/reference/app-information/screenshot-specifications/)의 표는 필수 조건을 큰 화면 쪽에 적었다. 둘 다 있으면 어느 쪽이 맞아도 제출에서 막히지 않는다. 공개 서버에 운영자가 준비한 콘텐츠로만 찍고 다른 회원의 닉네임·댓글이 보이지 않게 한다.

1. 앱 첫 화면: 라이브가 켜져 있는 노을 캠프장
2. 라이브 시청과 댓글(다른 기기에서 콘텐츠 계정으로 방송을 켜고 찍는다)
3. 다시 보기 목록
4. 다시 보기: 재생, 댓글, 신고·차단이 한 화면에 보인다

### 심사 계정 준비

심사자가 탈퇴를 시험하면 그 회원의 다시 보기와 댓글도 함께 지워지고, 자기 콘텐츠는 신고·차단할 수 없다. 그래서 **콘텐츠의 주인과 심사자가 로그인할 계정을 나눈다.** 방송자를 차단하면 그 회원의 댓글도 숨겨지므로, 다시 보기와 댓글의 주인도 나눈다. 같으면 방송자를 먼저 차단한 심사자가 댓글의 신고·차단을 해 볼 수 없다.

| 계정 | 쓰는 사람 | 할 일 |
|---|---|---|
| 콘텐츠 계정(운영자의 일반 회원) | 운영자만 | 다시 보기를 올려 둔다. 심사자에게 알려 주지 않는다 |
| 댓글 계정(운영자의 다른 일반 회원) | 운영자만 | 그 다시 보기에 댓글을 단다. 심사자에게 알려 주지 않는다 |
| `appreview` | 심사자 | 로그인·방송·댓글·신고·차단 |
| `appreview2` | 심사자 | 탈퇴 시험 전용. 지워져도 나머지 확인이 막히지 않는다 |

- [x] 공개 서버에 네 회원을 만든다.
- [x] `appreview` 비밀번호는 로그인 정보 칸에, `appreview2` 비밀번호는 메모의 `<제출할 때 입력>` 자리에 App Store Connect에서만 적는다.
- [x] 콘텐츠 계정으로 직접 만들었거나 권리가 있는 영상을 다시 보기로 올리고, 댓글 계정으로 댓글을 몇 개 단다.
- [ ] `appreview`로 로그인해 그 다시 보기와 댓글에 신고·차단 버튼이 보이는지 확인한다. 방송자를 차단해도 댓글이 남는지 본 뒤 차단을 해제해 둔다.
- [ ] 심사 결과가 나올 때까지 네 계정과 콘텐츠를 지우지 않는다.
- [ ] 반려되어 다시 낼 때는 심사자 계정 둘을 새 아이디로 만들고, 로그인 정보 칸과 메모의 아이디·비밀번호를 바꾼다. 같은 대상은 한 회원이 한 번만 신고할 수 있고 취소할 수 없어서, 앞 심사에서 쓴 계정으로는 "이미 신고한 대상"이라고 거절될 수 있다. 콘텐츠·댓글 계정은 그대로 쓰되, 다시 보기와 댓글이 남아 있는지 확인한다.

### 심사 메모

영어로만 낸다. 메모 칸은 4,000바이트까지인데 같은 내용을 한국어로 한 번 더 쓰면 안내를 고칠 여유가 없다. 화면 글자는 한국어라, 심사자가 누를 버튼은 한국어 글자와 영어 뜻을 함께 적는다. 연락처 이름·전화번호는 App Store Connect에만 적는다.

```text
Tadak Live is a live streaming and video replay service. With this iPhone app, users can watch and broadcast. The app is in Korean, so button names below are given in Korean with an English meaning.

SIGN-IN
Please use the demo account in the Sign-In Information section. On the first screen, tap "로그인" (Log in). Watching does not require an account. Broadcasting, commenting, uploading, reporting and blocking do.

WATCH
- Replay: choose a video under "다시 보기" (Replays) on the first screen. We have prepared one.
- Live: a live broadcast appears on the first screen only while someone is broadcasting.

BROADCAST (camera and microphone)
Tap "불 피우기" (Light a fire) on the first screen. The app asks for the camera and microphone there and uses them to send live video and sound to viewers. We do not store live video or sound on our servers. iOS pauses the camera when the app goes to the background. The camera and microphone may also be used if the user records a video when uploading.

REPORT AND BLOCK
Open the prepared replay. The video, its comments and these buttons are on the same screen.
- "방송 신고" (Report broadcast), "방송자 신고" (Report broadcaster), "방송자 차단" (Block broadcaster)
- On each comment: "신고" (Report), "작성자 신고" (Report author), "작성자 차단" (Block author)
- To unblock: "내 계정" (My account) on the first screen > "차단한 회원" (Blocked members) > "해제" (Unblock)

ACCOUNT DELETION
Deletion is immediate and permanent, so please switch to this second account first:
ID: appreview2 / Password: <제출할 때 입력>
1. On the first screen, tap "내 계정" (My account), then "로그아웃" (Log out) at the top of that page.
2. Go back to the first screen, tap "로그인" (Log in) and sign in as appreview2.
3. Tap "내 계정" (My account) > "회원 탈퇴" (Delete account), enter the password and tap "탈퇴하기" (Delete).

HOW WE HANDLE USER-GENERATED CONTENT
- We check reports within 24 hours, and can remove content and suspend accounts. Suspension applies to the account; version 1.0 does not prevent the same person from creating a new account.
- Blocking hides a member's comments and their broadcasts in the web list, and prevents them from commenting on your broadcasts. In version 1.0 the app's own broadcast list does not yet apply blocks; this is planned for the next version.
- Comments, titles and nicknames containing banned words are rejected.
- Users must agree to our terms, which include a zero-tolerance policy, when signing up.
- Contact: support@zoek.im

HOW THE APP IS BUILT
The broadcast list and the replay screen, including its comments, reporting and blocking, are app screens. Sign-in, broadcasting, uploading and live viewing open our own service's web screens inside the app, so that moderation and account features behave the same on every platform.

PAYMENTS
The app has no purchases or donations.
```

## 4. 다운로드 페이지 iPhone 링크 (#89)

`/download`의 iPhone 안내는 설정 `chzzk.mobile.ios-url`(환경변수 `CHZZK_MOBILE_IOS_URL`)을 따른다. 비어 있으면 "준비하고 있어요", 값이 있으면 **App Store에서 받기** 버튼이 보인다.

**공개한 날 켜는 방법**

1. App Store Connect에서 출시 버튼을 누르고, App Store 링크가 다른 기기에서 열리는지 본다. 승인만 된 상태에서는 링크가 열리지 않는다.
2. `deploy/k3s/app.yaml`의 `CHZZK_MOBILE_IOS_URL` 값에 그 링크를 넣어 머지한다. 배포가 끝나면 반영된다.
3. `https://tadak.zoek.im/download`에서 버튼을 눌러 App Store가 열리는지 확인한다.

값이 `https://apps.apple.com/…/id<숫자>` 형식이 아니면 서버가 시작되지 않아 배포가 이전 버전으로 되돌려진다. 끌 때는 같은 값을 `""`로 되돌려 머지한다.

## 5. 제출 전 점검표 (#90)

2027-01-02에 TestFlight로 설치한 iPhone에서 빌드 5를 확인했다. 확인한 항목은 [#90의 목록](https://github.com/zoek1211/tadak-live/issues/90#issuecomment-8281372788)에 있다.

## 6. App Store 정식 심사 제출과 출시 (#91)

- **제출:** 2027-01-02, 버전 1.0, 빌드 5, 출시 방식 수동
- **심사 중에는 `main`에 병합하지 않는다.** 문서만 바꿔도 `deploy.yml`이 공개 서버를 다시 배포한다

<!-- #91에서 채운다: 승인일, 출시 버튼을 누른 날, App Store 링크, 다른 기기 설치 확인 -->

## 7. 심사 결과와 반려 대응 (#92)

<!-- #92에서 채운다: 심사 결과(통과 또는 반려 사유와 대응)를 시간순으로 -->
