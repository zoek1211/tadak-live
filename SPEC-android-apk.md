# Spec: android-apk — V1

Status: approved(2026-12-11) · 모듈 지도: `CAPABILITY-MAP-mobile.md` · 의도: `docs/intent/mobile-release.md`("Android는 서명한 APK를 다운로드 페이지에서 배포") · 앞 모듈: `mobile-app` #53 · 목표: 12/19

## Objective

`mobile-app`이 만든 Android 앱을 **서명한 APK**로 빌드해 GitHub Releases에 올리고, 다운로드 페이지(`/download`)에서 받게 한다. Google Play 정식 출시는 이번 범위가 아니다(테스터 12명 요건, 의도 문서).

사용자:
- **Android 사용자·면접관:** `/download`에서 APK를 받아 설치 안내대로 설치한다.
- **운영자:** `main`에 앱 변경이 들어가면 새 APK가 자동으로 올라가고, 다운로드 링크는 그대로다.

## 가정

1. **CI에서 빌드·서명·업로드한다.** 데스크톱처럼 `main` 푸시(`desktop/**` 변경)마다 GitHub Actions가 빌드한다. 새 워크플로 `android.yml`을 두고 `desktop.yml`은 바꾸지 않는다. 러너는 `ubuntu-latest`, Java 17, Android SDK·NDK, Rust Android 대상. **CI 구성이 하루를 넘기면** 1.0만 이 Mac에서 빌드해 수동으로 올리고 CI는 바로 다음에 한다(Risks).
2. **대상 ABI는 arm64 하나.** `pnpm tauri android build --apk --target aarch64`. 지금 쓰이는 Android 폰은 거의 모두 arm64이고, 네 ABI를 모두 넣으면 파일이 몇 배 커진다. 32비트 폰과 x86 에뮬레이터는 지원하지 않는다고 페이지에 적는다(에뮬레이터 확인은 개발 빌드로).
3. **서명 키(키스토어).**
   - `keytool`로 업로드 키스토어를 한 번 만든다(유효기간 25년 이상). 
   - 키스토어 파일은 base64로 GitHub Secret(`ANDROID_KEYSTORE_BASE64`)에, 비밀번호·별칭은 각각 Secret에 둔다. CI가 실행 중에만 파일로 풀고 끝나면 지운다.
   - **키스토어를 잃어버리면 이미 설치한 사람들이 업데이트를 받을 수 없다**(같은 키로 서명해야 업데이트로 인정). 그래서 원본을 비밀번호 관리자에도 백업한다. 나중에 Google Play에 올릴 때 이 키를 업로드 키로 쓸 수 있다.
   - **빌드와 서명을 나눈다.** gradle(`build.gradle.kts`)에는 서명 설정을 넣지 않고, `pnpm tauri android build`는 늘 서명 없는 APK를 만든다(PR 빌드와 같은 경로). 서명은 그다음에 Android SDK의 `zipalign` → `apksigner sign`으로 따로 한다. 빌드 단계에서는 pnpm 설치 스크립트·cargo `build.rs`·gradle 플러그인 같은 의존성 코드가 돌기 때문에, 키를 그 단계에 주면 의존성 코드가 키를 읽을 수 있다. 로컬에서도 같은 두 명령으로 서명한다(`keystore.properties` 불필요, 키스토어 경로와 비밀번호는 명령 인자·프롬프트로).
4. **버전.** `1.0.<워크플로 실행 번호>`. Tauri는 `versionCode`를 따로 주지 않으면 `major×1000000 + minor×1000 + patch`로 만든다. 그러면 실행 번호가 1000을 넘을 때 `1.1.0`과 같은 값이 되는 등 꼬일 수 있으므로 **`versionCode`를 실행 번호로 직접 준다**(`bundle.android.versionCode`를 `--config`로 덮어씀). 실행 번호는 늘 커지므로 업데이트 설치가 된다. 만든 APK의 `versionCode`를 `aapt dump badging`으로 확인한다. **주의:** 워크플로 파일을 새로 만들거나 이름을 바꾸면 실행 번호가 1로 돌아가 업데이트 설치가 막힌다. 그럴 때는 `versionCode = 오프셋 + 실행 번호`로 마지막 값보다 크게 만든다.
5. **Releases와 "latest" 문제.** 데스크톱 워크플로는 Release를 `--latest`로 만들고, 다운로드 페이지가 `releases/latest/download/<파일>`로 데스크톱 파일을 가리킨다. Android Release가 "latest"가 되면 **데스크톱 다운로드 링크가 깨진다.** 그래서:
   - 버전별 Release `android-v1.0.N`은 `--latest=false`로 만든다(기록용). **`android-latest` Release를 처음 만들 때도 `--latest=false`를 준다.** 빠뜨리면 그 순간 데스크톱 링크가 깨진다.
   - 고정 주소용으로 **움직이는 Release `android-latest`** 하나를 두고, 빌드마다 같은 이름의 APK를 덮어쓴다(`gh release upload --clobber`). 다운로드 주소는 `…/releases/download/android-latest/Tadak-Live-android-arm64.apk`로 고정된다. **알려진 한계:** `--clobber`는 기존 파일을 지운 뒤 올리므로, 업로드하는 몇 초~1분 사이 고정 주소가 404가 되거나 본문의 SHA-256과 파일이 잠깐 어긋날 수 있다. 파일을 먼저 올리고 본문을 나중에 고친다.
   - Release 본문에 APK의 SHA-256을 적는다(받은 파일이 맞는지 확인용).
6. **다운로드 페이지.** `/download`에 Android 카드를 더한다: Android 7.0 이상(Tauri 기본 최소 SDK, 구현 때 확인), arm64, 파일 크기, "받기" 버튼. 설치 안내:
   - 브라우저(Chrome)에서 받은 뒤 "출처를 알 수 없는 앱 설치"를 그 브라우저에 허용
   - Play 프로텍트 경고가 뜨면 "세부정보 → 그래도 설치"
   - 왜 경고가 뜨나: Play 스토어가 아닌 곳에서 받는 앱이라서. 파일은 이 저장소 GitHub Actions가 공개 소스로 빌드한 것(데스크톱과 같은 설명)
   - 새 버전은 같은 링크에서 다시 받아 설치하면 업데이트된다(자동 업데이트 없음)
   - 링크 주소는 설정 값(`chzzk.mobile.android-url`)으로 둔다. "휴대폰에서는" 절의 "앱이 따로 없습니다" 문장은 `ios-release`의 iPhone 안내와 함께 고친다.
7. **PR에서는 빌드만 확인한다.** `desktop/**`를 바꾸는 PR에서 서명 없는 APK 빌드가 되는지 확인한다(Secret이 필요 없게). 트리거는 `pull_request`만 쓰고 **`pull_request_target`은 쓰지 않는다.** `pull_request_target`은 포크 PR의 코드를 Secret이 있는 환경에서 돌릴 수 있어 서명 키가 새어 나갈 수 있다. 시간이 오래 걸리면 PR 확인은 Deferred로 미룬다.
8. **워크플로 권한과 비밀 정리.**
   - **`release` job은 job 단위 `if`로 `main` 푸시에서만 돈다.** 단계마다 `if`를 거는 대신 job 전체에 걸어, PR 실행이 만든 아티팩트를 내려받는 단계조차 실행되지 않게 한다.
   - **job을 둘로 나눈다.** `build` job(`contents: read`, Secret 없음)이 서명 없는 APK를 만들어 아티팩트로 올리고, `release` job(`main` 푸시에서만, `contents: write`)이 아티팩트를 받아 서명하고 Release를 만든다. 빌드와 Release가 한 job이면 빌드 중 도는 의존성 코드도 쓰기 토큰을 갖게 되기 때문이다. `release` job은 의존성을 설치하지 않고 SDK 도구(`zipalign`, `apksigner`)와 `gh`만 쓴다.
   - **옛 빌드가 새 빌드를 덮지 않게 한다.** `concurrency`는 `release` job에만 걸리므로 `build` job은 나란히 돌고, 늦게 끝난 옛 빌드가 나중에 Release를 만들 수 있다. 그래서 `release` job은 서명 전에 `android-latest`에 올라간 APK를 내려받아 `aapt dump badging`으로 `versionCode`를 직접 읽고(본문 값은 업로드와 본문 수정 사이에 실패하면 어긋날 수 있어 믿지 않는다), 이 빌드의 값이 더 클 때만 진행하고 아니면 건너뛴다(실패가 아니라 "더 새 빌드가 이미 있음" 안내).
   - **latest 확인 단계.** `release` job의 마지막 단계에서 `gh api repos/{owner}/{repo}/releases/latest`의 태그가 `desktop-`으로 시작하는지 확인하고, 아니면 job을 실패시킨다(성공 기준 3). 1차 방어는 `--latest=false`이고 이 단계는 깨진 것을 빨리 알리는 사후 검사다(되돌리기는 Risks).
   - 키스토어 base64와 비밀번호 Secret은 `release` job 안에서도 **한 단계에만** 넣는다: 그 단계가 base64를 파일로 풀고, `zipalign`·`apksigner`로 서명하고, 끝에서 파일을 지운다(실패 대비 `if: always()` 정리 단계는 파일만 지우고 Secret은 받지 않는다).
   - `aapt`·`zipalign`·`apksigner`는 `sdkmanager "build-tools;<버전>"`으로 버전을 지정해 설치하고 그 경로(`$ANDROID_HOME/build-tools/<버전>/`)를 쓴다. 러너 이미지마다 미리 깔린 버전이 달라서다.
   - `android-latest` 태그는 처음 만든 커밋에 고정되고 파일만 바뀌므로, 본문에 **빌드한 커밋 SHA**와 `versionCode`·SHA-256을 함께 적는다. 비밀번호는 `${{ secrets.* }}`로만 써서 로그에서 자동으로 가려지게 하고, `echo`·`set -x`로 찍지 않는다.
   - 서드파티 액션(공식 `actions/*` 밖)은 태그가 아니라 커밋 SHA로 고정한다. 서명 키가 있는 작업에서 태그가 바뀐 액션이 돌면 키가 새어 나갈 수 있다.
   - 서명 단계와 Release 단계는 **`main` 푸시에서만**(`if: github.event_name == 'push' && github.ref == 'refs/heads/main'`) 돈다. PR 실행에는 Secret이 아예 쓰이지 않는다.
   - 키스토어를 파일로 푼 뒤에는 실패해도 지우도록 `if: always()` 정리 단계를 둔다.
   - `concurrency: { group: android-release, cancel-in-progress: false }`로 Release 실행을 한 번에 하나만 돌린다. 푸시가 연달아 들어와 두 실행이 겹치면 오래된 빌드가 `android-latest`에 나중에 올라가거나, APK와 본문의 SHA-256이 서로 다른 빌드의 것이 될 수 있다.

## Tech Stack

GitHub Actions(`ubuntu-latest`, `actions/setup-java` 17, Android SDK·NDK 설치 액션, Rust `aarch64-linux-android`), Tauri 2 Android 빌드, `gh release`. 서버는 설정 값 하나와 다운로드 템플릿.

## Commands

```bash
# 키스토어 만들기(한 번, 로컬. 파일과 비밀번호는 커밋하지 않음)
keytool -genkey -v -keystore tadak-upload.jks -keyalg RSA -keysize 2048 -validity 10000 -alias tadak
base64 -i tadak-upload.jks | pbcopy        # GitHub Secret ANDROID_KEYSTORE_BASE64 에 붙여 넣기

# 로컬 릴리스 빌드: 서명 없이 빌드한 뒤 따로 서명(CI와 같은 순서)
cd desktop && pnpm tauri android build --apk --target aarch64
# zipalign 은 서명 전에 해야 한다(apksigner 서명 뒤에 정렬하면 서명이 깨짐)
zipalign -p -f 4 <서명 안 된 APK> aligned.apk
apksigner sign --ks ../tadak-upload.jks --ks-key-alias tadak --out Tadak-Live-android-arm64.apk aligned.apk   # 비밀번호는 프롬프트로
apksigner verify --print-certs Tadak-Live-android-arm64.apk

# 설치 확인(에뮬레이터는 arm64 이미지 또는 실기기)
adb install -r <apk 경로>
```

## Project Structure

```
.github/workflows/android.yml                 → PR: 서명 없는 빌드 / main(desktop/** 변경): 서명 빌드·Release
desktop/src-tauri/gen/android/.gitignore      → *.jks 제외 확인(루트 .gitignore 에도)
src/main/resources/templates/download/index.html → Android 카드·설치 안내
src/main/java/kr/devcourse/chzzk/download/…   → chzzk.mobile.android-url 설정 바인딩
src/main/resources/application.properties
src/test/java/kr/devcourse/chzzk/DownloadPageWebTest.java
README.md                                     → Android 배포 방식, 키 백업 안내, Secrets 목록
```

## Code Style

워크플로는 `desktop.yml`의 방식(경로 필터, 실행 번호 버전, 고정 파일 이름, 단계마다 주석)을 따른다. 비밀 값은 `${{ secrets.* }}`로만 쓰고 로그에 찍지 않는다.

## Testing Strategy

- **MockMvc:** `/download`에 Android 카드·고정 링크·설치 안내가 있다. 설정이 비어 있으면 Android 카드를 숨긴다.
- **CI:** PR에서 서명 없는 빌드 성공, `main`에서 서명 빌드와 두 Release(버전별, `android-latest`) 생성. 데스크톱 Release가 여전히 "latest"인지 확인한다.
- **수동:** Android 에뮬레이터(arm64 이미지) 또는 빌린 실기기에 고정 링크의 APK를 설치해 `mobile-app` 확인 항목을 본다. 한 번 더 빌드한 APK로 **업데이트 설치**가 되는지 확인한다(같은 키 서명 확인).

## Boundaries

- **Always:** 키스토어·비밀번호는 Secrets와 비밀번호 관리자에만, 버전별 Release는 `--latest=false`, 고정 파일 이름.
- **Ask first:** 데스크톱 워크플로 변경, 키스토어 새로 만들기(기존 설치본 업데이트가 끊김), 원스토어·갤럭시 스토어 제출, Release 지우기.
- **Never:** 키스토어(`*.jks`) 커밋, 빌드 단계(의존성 코드가 도는 단계)에 서명 Secret 주기, 비밀 값 로그 출력, Android Release를 "latest"로 표시.

## Success Criteria

1. `main`에 `desktop/**` 변경이 들어가면 서명한 arm64 APK가 `android-v1.0.N`과 `android-latest`에 올라간다.
2. `https://github.com/zoek1211/tadak-live/releases/download/android-latest/Tadak-Live-android-arm64.apk`가 최신 APK를 내려준다.
3. 데스크톱 고정 링크(`releases/latest/download/…`)가 계속 데스크톱 파일을 가리킨다.
4. APK가 Android 기기(또는 arm64 에뮬레이터)에 설치되고 `mobile-app` 확인 항목을 통과한다. 다음 빌드로 업데이트 설치가 된다.
5. `/download`에 Android 카드와 설치 안내가 있다.
6. 저장소에 키스토어·비밀번호가 없다.
7. README에 배포 방식과 키 백업 안내가 있다.

## Out of Scope (Deferred)

- Google Play 출시 → 테스터 12명 요건, 1월 이후
- 원스토어·갤럭시 스토어 → 의도 문서의 선택 항목. 시간이 남으면 별도 작업
- 앱 안 업데이트 알림 → V2
- 32비트·x86 APK, AAB(App Bundle) → 스토어 제출 때

## Risks

| 위험 | 영향 | 대응 |
|---|---|---|
| CI에서 Android SDK·NDK 구성이 오래 걸림 | 중 | 하루를 넘기면 1.0은 로컬 빌드 수동 업로드, CI는 다음 |
| 키스토어 분실 | 상 | 비밀번호 관리자 백업 + Secret. 새 키가 필요해지면 사용자에게 삭제 후 재설치 안내 |
| 빌드 단계의 의존성 코드가 APK를 바꿔 놓고 `release` job이 그 APK에 정식 서명 | 중 | 키 유출과는 다른 위험이라 받아들이되 줄인다: `pnpm install --frozen-lockfile`, `cargo build --locked`로 잠금 파일에 적힌 버전만 쓰고, 잠금 파일을 바꾸는 PR은 따로 리뷰한다. 완전히 막지는 못한다(알려진 한계) |
| latest 확인 단계가 실패 | 중 | 이 단계는 사후 확인이다(1차 방어는 `--latest=false`). 실패하면 README 절차대로 데스크톱 Release를 다시 latest로 지정한다: `gh release edit desktop-v<최신> --latest` |
| Android Release가 "latest"를 가져가 데스크톱 링크가 깨짐 | 상 | 가정 5, Success Criteria 3을 CI에서 확인 |
| Play 프로텍트가 설치를 막음 | 중 | 설치 안내에 "그래도 설치" 단계 |
| Android 실기기가 없어 실제 폰 동작을 못 봄 | 중 | arm64 에뮬레이터 이미지로 확인(Apple Silicon Mac에서 빠름), 가능하면 지인 폰 |

## Decisions (2026-12-11 승인)

1. **CI 빌드**(늦어지면 1.0만 수동).
2. **arm64 APK 하나.**
3. **버전별 Release는 latest 아님 + 움직이는 `android-latest` Release로 고정 주소.**
4. **다운로드 페이지 링크는 설정 값.**

## Open Questions

없음. 결정은 2026-12-11 모두 승인.
