# Implementation Plan: android-apk

Source spec: `SPEC-android-apk.md`(2026-12-11 승인) · 모듈 지도: `CAPABILITY-MAP-mobile.md` · 의도: `docs/intent/mobile-release.md`

**상태: 계획(2026-12-11).** 작업은 GitHub Issues에서 관리한다. 부모 이슈 #72 아래 하위 이슈이고, 순서는 차단(blocked-by) 관계로 걸려 있다. 작업 내용·완료 조건은 각 이슈가 기준이다.

## Overview

키스토어를 만들어 로컬에서 서명 빌드가 되는 것을 먼저 확인하고, 같은 서명을 CI(`android.yml`)로 옮겨 Release에 올린다. 다운로드 페이지 Android 카드는 별도 작업으로 나란히 하고, 설치·업데이트 확인으로 닫는다. **목표: 12/19.**

## Architecture Decisions

- **로컬 서명 빌드를 먼저.** CI에서 서명이 실패하면 원인이 키인지 CI 환경인지 가리기 어렵다. 로컬에서 서명 APK가 설치·업데이트되는 것을 확인한 뒤 CI로 옮긴다. CI가 하루를 넘기면 1.0은 로컬 빌드를 수동으로 올린다(스펙 결정 1).
- **Release 두 개:** 버전별 `android-v1.0.N`(`--latest=false`), 고정 주소용 `android-latest`(APK 덮어쓰기). 데스크톱 "latest"를 건드리지 않는다.
- **다운로드 링크는 설정 값 `chzzk.mobile.android-url`.** 비어 있으면 Android 카드를 숨긴다.

## Task List

| 순서 | 이슈 | 작업 | 먼저 끝나야 하는 작업 | 목표일 |
|---|---|---|---|---|
| 1 | #73 | 키스토어와 로컬 서명 빌드 | `mobile-app` #54 | 12/17 |
| 2 | #74 | CI 워크플로 `android.yml`과 Release | 1 | 12/18 |
| 3 | #75 | 다운로드 페이지 Android 카드 | — | 12/18 |
| 4 | #76 | 설치·업데이트 확인과 README | 2, 3, `mobile-app` #59 | 12/19 |
| — | | **Checkpoint 완료:** Success Criteria 1~7, 사용자 검토 후 Status implemented | | 12/19 |

#74만 `ready-for-agent`(CI 작업은 에이전트가 구현, Secrets 등록은 사용자). 나머지는 `ready-for-human`(사용자가 직접 구현, 에이전트는 힌트·리뷰). 2026-12-11 나눔.

### 1. 키스토어와 로컬 서명 빌드
- `keytool`로 업로드 키스토어 생성, 비밀번호 관리자에 백업, `pnpm tauri android build --apk --target aarch64`로 서명 없는 APK를 만든 뒤 `zipalign` → `apksigner sign`으로 서명(gradle에는 서명 설정을 넣지 않음, 스펙 가정 3), arm64 에뮬레이터에 설치. 버전을 하나 올려 다시 빌드해 **업데이트 설치**가 되는지 확인.
- 루트 `.gitignore`에도 `*.jks`를 넣어 이중으로 막는다.
- Files: `desktop/src-tauri/gen/android/.gitignore`, `.gitignore`, `docs/release/android.md`(서명 명령)

### 2. CI 워크플로 `android.yml`과 Release
- PR(`desktop/**` 변경): 서명 없는 빌드. `main` 푸시: `build` job(Secret 없음, `contents: read`)이 서명 없는 APK를 아티팩트로 → `release` job(`contents: write`)이 Secrets(`ANDROID_KEYSTORE_BASE64`, 비밀번호·별칭)로 `zipalign`·`apksigner` 서명 → `android-v1.0.<실행 번호>`(`--latest=false`, SHA-256 본문) → `android-latest`에 덮어쓰기. 데스크톱 Release가 여전히 latest인지 워크플로에서 확인.
- 권한: 기본 `contents: read`, `release` job만 `contents: write`. 서명·Release 단계는 `main` 푸시에서만. 키스토어 정리 단계는 `if: always()`. Release 실행은 `concurrency` 그룹으로 하나씩. `release` job은 `android-latest` 본문의 `versionCode`보다 클 때만 진행(옛 빌드가 덮지 않게). `android-latest`가 아직 없거나 본문에 값이 없으면(첫 실행) 진행.
- 서명 키를 다루는 워크플로라 `ready-for-agent`여도 **사용자가 PR을 직접 리뷰한 뒤 병합**한다. 볼 곳: `permissions`, `main` 조건, `pull_request_target` 미사용, `release` job이 받는 아티팩트 이름·경로. 의존성 설치는 `pnpm install --frozen-lockfile`·`cargo --locked`. 마지막 단계에서 `gh api repos/{owner}/{repo}/releases/latest`의 태그가 `desktop-`으로 시작하는지 확인하고 아니면 실패시킨다(스펙 성공 기준 3). 이 확인은 깨진 것을 빨리 알리는 사후 검사이고, 되돌리는 명령은 README에 적는다. `versionCode`는 실행 번호로 직접 주고 `aapt dump badging`으로 확인(스펙 4·8).
- Secrets 등록은 사용자가 직접(값을 채팅에 붙여 넣지 않음).
- Files: `.github/workflows/android.yml`

### 3. 다운로드 페이지 Android 카드
- 테스트 먼저: 설정이 있으면 Android 카드(지원 버전·arm64·받기·설치 안내·Play 프로텍트·업데이트 방법), 비어 있으면 숨김.
- Files: `download/…`(설정 바인딩), `templates/download/index.html`, `static/css/app.css`, `application.properties`, `DownloadPageWebTest.java`

### 4. 설치·업데이트 확인과 README
- 고정 링크에서 받은 APK를 arm64 에뮬레이터(가능하면 실기기)에 설치해 `mobile-app` 확인 항목, 다음 빌드로 업데이트 설치 확인. 배포 설정에 `chzzk.mobile.android-url`.
- README: Android 배포 방식, Secrets 목록, **키 백업 안내**.
- Files: `README.md`, 배포 설정

## 병렬 가능

- 3은 다른 작업과 무관하게 언제든 할 수 있다. `ios-release`의 다운로드 링크 작업이 이 작업 뒤에 온다(같은 템플릿).

## Risks and Mitigations

| Risk | Impact | Mitigation |
|------|--------|------------|
| CI의 Android SDK·NDK 구성이 오래 걸림 | Medium | 1번에서 로컬 성공을 먼저. 하루 넘기면 1.0은 수동 업로드 |
| 키스토어 분실 | High | 1번에서 백업을 Acceptance로 |
| 데스크톱 latest 링크가 깨짐 | High | 2번에서 워크플로가 직접 확인 |
