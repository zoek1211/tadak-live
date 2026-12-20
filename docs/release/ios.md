# iOS 출시 기록

타닥 라이브 iOS 앱을 TestFlight와 App Store에 올린 절차와 결과를 적는 문서입니다. 다음에 같은 일을 할 사람이 순서대로 따라 할 수 있도록 화면 위치와 명령을 씁니다. 결정과 완료 기준은 [SPEC-ios-release.md](../../SPEC-ios-release.md), 작업 순서는 [tasks/plan-ios-release.md](../../tasks/plan-ios-release.md)에 있습니다.

**비밀 값은 적지 않습니다.** App Store Connect API 키, 심사용 계정 비밀번호가 여기에 해당합니다. 팀 ID는 비밀은 아니지만 저장소에 두지 않고 `APPLE_DEVELOPMENT_TEAM` 환경변수로만 넣습니다(스펙 가정 2).

## 진행 상황

목표일은 계획 당시(2026-12-11) 값이고, 지우지 않고 계획 대비 기록으로 둡니다. 12월 안의 최소 성공 기준은 **12/31까지 TestFlight 공개 링크**입니다(스펙 Success Criteria 3).

**일정 (12/20 기준):** 1단계가 5일, 2단계가 6일 늦게 끝나 3~6단계의 목표일을 `새 목표일`로 다시 잡았습니다. 베타 심사가 하루 안팎 걸린다고 보고, 반려가 한 번 나도 12/31 전에 다시 낼 수 있게 외부 베타 제출(5단계)을 12/23에 둡니다.

| 단계 | 이슈 | 목표일 | 새 목표일 | 상태 |
| --- | --- | --- | --- | --- |
| 1. App ID·App Store Connect 앱 등록 | [#86](https://github.com/zoek1211/tadak-live/issues/86) | 12/13 | | 완료(12/18, 5일 늦음: [번들 ID 문제](#겪은-문제-번들-id가-무료-개인-팀에-잡혀-있음)) |
| 2. 내부 TestFlight 첫 업로드 | [#87](https://github.com/zoek1211/tadak-live/issues/87) | 12/14 | | 완료(12/20, 6일 늦음: [로그인·아이콘 문제](#겪은-문제)) |
| 3. 등록 정보·개인정보 라벨·스크린샷·심사 계정 | [#88](https://github.com/zoek1211/tadak-live/issues/88) | 12/17 | 12/22 | |
| 4. 다운로드 페이지 iPhone 링크 | [#89](https://github.com/zoek1211/tadak-live/issues/89) | 12/18 | 12/22 | |
| 5. 외부 베타 심사 제출 | [#90](https://github.com/zoek1211/tadak-live/issues/90) | 12/18 | 12/23 | |
| 6. 공개 링크·App Store 정식 심사 제출 | [#91](https://github.com/zoek1211/tadak-live/issues/91) | 12/20 | 12/26 | |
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

<!-- #88에서 채운다: 등록 정보 원문, 개인정보 라벨 답, 연령 등급 설문 답, 스크린샷 목록, 심사 메모 원문(비밀번호 제외, 차단 한계·이용 정지 계정 단위 포함) -->

## 4. 다운로드 페이지 iPhone 링크 (#89)

<!-- #89에서 채운다: 설정 chzzk.mobile.ios-url 을 넣는 곳과 값을 바꾸는 방법(TestFlight → App Store) -->

## 5. 제출 전 점검표와 외부 베타 심사 제출 (#90)

<!-- #90에서 채운다: 스펙 Boundaries의 점검표와 각 항목 결과, 외부 그룹 "공개 베타", 베타 심사 정보, 제출일 -->

## 6. 공개 링크와 App Store 정식 심사 제출 (#91)

<!-- #91에서 채운다: 베타 심사 결과, 공개 링크를 켠 날, 다른 기기 설치 확인, 정식 심사 제출일 -->

## 7. 심사 결과와 반려 대응 (#92)

<!-- #92에서 채운다: 심사 결과(통과 또는 반려 사유와 대응)를 시간순으로 -->
