# Capability Map: 타닥 라이브 모바일 출시

승인: 2026-12-11. 의도는 `docs/intent/mobile-release.md`. 모듈 스펙은 루트의 `SPEC-<모듈 id>.md`이고, 무엇이 있는지는 이 표가 기준이다. OCI 배포 모듈은 `CAPABILITY-MAP.md`에 있다.

| 모듈 id | 하는 일 | 먼저 있어야 하는 모듈 |
|---|---|---|
| `legal-pages` | 개인정보처리방침(`/privacy`)과 지원·연락처 페이지. 두 스토어 등록에 넣을 고정 URL | — |
| `account-deletion` | 로그인한 회원이 웹 화면에서 스스로 탈퇴. 회원이 만든 방송·댓글·후원 기록의 처리 규칙 | — |
| `ugc-moderation` | 방송·댓글·회원 신고, 회원 차단, 금지어 필터, 이용약관(무관용)과 가입 시 동의, 운영자 신고 처리·이용 정지 | `account-deletion`(세션 끊기 필터 #69를 이용 정지에 재사용) |
| `mobile-app` | `desktop/`의 Tauri 앱을 iOS·Android 대상으로 확장. 창 하나에서 화면 이동, 모바일 권한(capabilities), 아이콘, 플랫폼별 식별자 | — (쓰는 API는 이미 있는 `broadcast-api`) |
| `ios-release` | 서명, App Store Connect 등록 정보, 개인정보 라벨, 스크린샷, 내부 TestFlight 점검, 정식 심사 제출 | `mobile-app`, `legal-pages`, `account-deletion`, `ugc-moderation` |
| `android-apk` | 서명한 APK 빌드, GitHub Releases 업로드, 다운로드 페이지에 Android 링크 추가 | `mobile-app` |

만드는 순서: `mobile-app` ∥ (`legal-pages`, `account-deletion`, `ugc-moderation`) → `android-apk` → `ios-release`

- `mobile-app`이 가장 불확실하다(모바일 빌드 환경, 웹뷰 동작). 그래서 서버 모듈 세 개와 **동시에** 시작해 위험을 먼저 확인한다.
- `android-apk`는 심사가 없어서 `mobile-app`이 끝나면 바로 낼 수 있다. 앱을 실제 기기에서 먼저 확인하는 역할도 한다.
- `ios-release`는 서버 모듈 세 개가 공개 서버에 배포된 뒤에 심사를 제출한다. 심사자가 탈퇴·신고 기능을 실제로 눌러 보기 때문이다.

## 일정(목표일)

핵심 경로의 서버 모듈 세 개에도 날짜를 둔다(2026-12-11). 서버 모듈 세 개의 스펙은 아직 없으므로 **12/12~13에 먼저 쓴다.**

| 모듈 | 스펙 | 끝(공개 서버 배포) |
|---|---|---|
| `mobile-app` | `SPEC-mobile-app.md` | 12/17 |
| `legal-pages` | 12/12 | 12/15 |
| `account-deletion` | 12/12 | 12/16 |
| `ugc-moderation` | 12/13 | 12/17 |
| `android-apk` | 12/17 | 12/19 |
| `ios-release` | 12/13 | 아래 iOS 단계 |

**2026-12-31 변경:** 외부 베타를 건너뛰고 내부 TestFlight 점검 뒤 바로 정식 심사로 간다(`SPEC-ios-release.md` 결정 5). 아래는 처음 계획의 기록이다.

**iOS 단계(2026-12-11).** TestFlight 공개 링크(외부 테스터)도 Apple의 **베타 앱 심사**를 거쳐야 한다. 그래서 12월 최소 성공 기준인 TestFlight에도 심사 일정이 있다. 베타 심사에서도 UGC(신고·차단)와 계정 삭제를 볼 수 있으므로 서버 모듈을 먼저 끝낸다.

| 단계 | 날짜 | 조건 |
|---|---|---|
| 내부 TestFlight 업로드 | 12/14 목표(`ios-release` 스펙과 `mobile-app` 1번 작업 뒤) | 심사 없음. 서명·업로드 경로를 일찍 확인 |
| 외부 베타 심사 제출 | 12/18 | 서버 모듈 세 개 배포 후(마지막 배포 12/17 다음 날) |
| TestFlight 공개 링크 | 12/20 목표 | 베타 심사 소요 시간은 확인하지 못함(보통 하루 안팎으로 알려짐) |
| App Store 정식 심사 제출 | 12/20 | |
| 반려 대응 | 12/28까지 | |

서버 모듈의 마지막 배포(12/17)와 외부 베타 심사 제출(12/18) 사이에 **하루 여유**가 있다. 세 모듈 중 어느 것이든 이틀 이상 밀리면 제출이 밀린다. 스펙은 12/12에 두 개(`legal-pages`, `account-deletion`), 12/13에 두 개(`ugc-moderation`, `ios-release`)로 나눠 쓴다.

## 모듈 공통 결정(2026-12-11 승인)

1. **앱 코드는 `desktop/`에 그대로 둔다.** 프런트엔드와 Rust 코드를 데스크톱과 같이 쓰고, 플랫폼 차이는 `platform()` 분기와 플랫폼별 설정 파일(`tauri.ios.conf.json`, `tauri.android.conf.json`)로 처리한다. 폴더 이름 변경은 하지 않는다(CI 경로 필터와 문서가 많이 바뀜).
2. **데스크톱 식별자(`live.tadak.desktop`)는 바꾸지 않는다.** 바꾸면 기존 데스크톱 설치본의 데이터 경로가 달라진다. 모바일 식별자는 플랫폼별 설정 파일에서 따로 정한다.
3. **서버 기능은 웹 화면으로 만든다.** 탈퇴·신고·차단은 Thymeleaf 웹 화면에 만들고, 앱은 그 화면을 연다. 데스크톱 앱 의도("로그인·댓글은 웹 화면으로")와 같은 방식이다.
4. **모바일 1.0에서는 후원 버튼을 보이지 않는다.** 웹에서는 그대로 둔다.
5. **비밀 값(iOS 인증서, Android 키스토어와 비밀번호)은 GitHub Secrets에만 둔다.** 저장소에 커밋하지 않는다.
6. **비용은 README 비용 표에 적는다.** Apple Developer Program 연 99달러.
