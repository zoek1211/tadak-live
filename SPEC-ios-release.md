# Spec: ios-release — V1

Status: approved(2026-12-11) · 모듈 지도: `CAPABILITY-MAP-mobile.md`(iOS 단계 표) · 의도: `docs/intent/mobile-release.md` · 앞 모듈: `mobile-app` #53, `legal-pages` #61, `account-deletion` #65, `ugc-moderation`

## Objective

`mobile-app`이 만든 iOS 앱을 내부 TestFlight로 확인한 뒤 **App Store 정식 심사**에 바로 제출해 공개한다. 외부 베타(TestFlight 공개 링크)는 거치지 않는다(결정 5, 2026-12-31).

| 단계 | 날짜 | 조건 |
|---|---|---|
| App Store Connect 앱 등록, 이름 확보 | 12/13 | Apple Developer Program 가입 완료(12/11) |
| 내부 TestFlight 업로드 | 12/14 | `mobile-app` #54 뒤. 심사 없음. 서명·업로드 경로 확인 |
| 제출할 빌드 업로드, 내부 TestFlight로 점검표 확인 | #88과 함께 | 빌드 3 이상 |
| App Store 정식 심사 제출 | 점검표 통과 뒤 | 스크린샷·설명·개인정보 라벨 준비 |
| 승인 뒤 수동 출시, `/download`에 App Store 링크 | 심사 통과 뒤 | 공개 서버 상태 확인 |
| 반려 대응 | 반려되면 | `SPEC-mobile-app.md` 결정 6 |

사용자:
- **나(운영자):** 이 문서의 절차대로 빌드하고 올리고 심사에 답한다. 대부분 App Store Connect 웹 화면에서 하는 일이라 **사용자가 직접 하는 단계가 많다.**
- **면접관·사용자:** App Store에서 설치한다.
- **심사자:** 테스트 계정과 심사 메모로 기능을 확인한다.

## 가정

1. **1.0은 이 Mac에서 수동으로 빌드·업로드한다.** CI 자동화는 서명 인증서·프로비저닝·API 키를 GitHub Secrets로 옮겨야 해서 하루 이상 걸린다. 마감 안에서는 손으로 하는 편이 빠르고, 절차를 직접 겪는 것이 이번 목표(출시 경험)와도 맞다. 자동화는 Deferred.
2. **서명은 Xcode 자동 서명.** 팀 ID는 환경변수(`APPLE_DEVELOPMENT_TEAM`)로 Tauri에 넘긴다. Tauri 2는 설정 `bundle.iOS.developmentTeam` 또는 이 환경변수를 쓴다. 팀 ID는 서명된 앱에 들어가는 값이라 비밀은 아니지만, 저장소에 두지 않고 환경에서 넣는다.
3. **빌드·업로드 명령.** `pnpm tauri ios build --export-method app-store-connect`로 `.ipa`를 만들고, **Transporter 앱** 또는 `xcrun altool --upload-app`(App Store Connect API 키)으로 올린다. 정확한 옵션은 구현할 때 Tauri 공식 문서 "App Store" 배포 절을 따른다. API 키(`.p8`)는 `~/.appstoreconnect/private_keys/`에만 두고 저장소에 넣지 않는다.
4. **버전.** 앱 버전 `1.0.0`(`tauri.ios.conf.json`), 빌드 번호는 올릴 때마다 1씩 늘린다. 같은 빌드 번호는 다시 올릴 수 없다.
5. **App Store Connect 등록 정보.**

   | 항목 | 값 |
   |---|---|
   | 이름 | 타닥 라이브(이미 쓰이면 "타닥 라이브 - 불가 방송" 등) |
   | 번들 ID | `im.zoek.tadaklive`(`im.zoek.tadak`은 무료 개인 팀에 잡혀 있어 바꿈, `SPEC-mobile-app.md` 결정 3) |
   | 기본 언어 | 한국어 |
   | 카테고리 | 엔터테인먼트(보조: 소셜 네트워킹) |
   | 가격·판매 국가 | 무료, 대한민국 |
   | 개인정보 처리방침 URL | `https://tadak.zoek.im/privacy` |
   | 지원 URL | `https://tadak.zoek.im/support` |
   | 저작권 | 2026 zoek1211 |
   | 연령 등급 | 설문에 사실대로 답한다. 사용자 생성 콘텐츠·라이브가 있어 높은 등급이 나올 수 있다 |
   | 제3자 콘텐츠 | 있음(사용자가 올린 영상·댓글) |

6. **개인정보 라벨(App Privacy).** 앱과 앱이 여는 웹 화면에서 수집하는 것을 기준으로 답한다. 추적(Tracking)은 하지 않는다.

   | 데이터 유형 | 수집 | 사용자와 연결 | 목적 |
   |---|---|---|---|
   | 사용자 ID(아이디) | 예 | 예 | 앱 기능 |
   | 이름(닉네임, 다른 사용자에게 보임) | 예 | 예 | 앱 기능. 실명이 아니어도 Apple은 "이름"으로 분류할 수 있어 넣는다(처리방침 표와 일치) |
   | 기타 사용자 콘텐츠(댓글·방송 제목, **신고 사유·설명**) | 예 | 예 | 앱 기능. 신고는 `ugc-moderation`이 더한다 |
   | 기타 데이터 유형(**차단한 회원 목록**, 이용 정지 시각) | 예 | 예 | 앱 기능. 차단은 내가 볼 콘텐츠를 거르는 데만 쓴다 |
   | 사진 또는 비디오(녹화방송 영상) | 예 | 예 | 앱 기능. 영상 등록은 웹에서 하지만 앱에서 재생된다 |
   | 구매 내역 | 아니요 | — | 앱에서 후원을 뺐다(`SPEC-mobile-app.md` 결정 7) |
   | 연락처·위치·진단·사용 데이터 | 아니요 | — | 수집하지 않음 |

   처리방침(`legal-pages`)과 내용이 같아야 한다. 다르면 둘 다 고친다.
7. **수출 규정(암호화).** 표준 HTTPS만 쓰므로 `Info.plist`에 `ITSAppUsesNonExemptEncryption = false`를 넣어 업로드마다 묻지 않게 한다.
8. **개인정보 매니페스트(PrivacyInfo.xcprivacy).** Apple은 특정 API를 쓰는 앱에 사용 이유 선언을 요구한다. Tauri가 만든 iOS 프로젝트에 필요한지 확실하지 않다. 첫 업로드(12/14) 뒤 Apple이 경고 메일(ITMS-91053 등)을 보내면 그때 `gen/apple`에 추가한다.
9. **심사용 테스트 계정.** 심사자가 로그인할 `appreview`, 탈퇴 시험용 `appreview2`, 다시 보기를 올려 둘 콘텐츠 계정, 댓글을 달 댓글 계정을 나눈다. 탈퇴하면 그 회원의 콘텐츠가 지워지고, 자기 콘텐츠는 신고할 수 없고, 방송자를 차단하면 그 회원의 댓글도 숨겨져서다. 다시 제출할 때는 심사자 계정 둘을 새로 만든다. 비밀번호는 App Store Connect에만 적고 저장소·문서에 남기지 않는다.
10. **심사 메모(영어. 누를 버튼은 화면의 한국어 글자를 함께 적는다).**
    - 테스트 계정 아이디·비밀번호
    - 앱 구성: 방송 목록은 앱 화면, 다시 보기·로그인·댓글·라이브 시청은 같은 서비스의 웹 화면을 앱 안에서 연다(`SPEC-mobile-app.md` 결정 8). 왜 그렇게 했는지 한 문장
    - 라이브는 누군가 방송 중일 때만 목록에 보인다. 심사 기간에 방송이 없으면 녹화방송으로 기능을 확인해 달라는 안내
    - UGC 대응: 신고(댓글·방송·회원), 차단, 금지어 필터, 이용약관 무관용 조항, 운영자가 24시간 안에 확인, 연락처 `support@zoek.im`. 이용 정지는 계정 단위(1.0은 같은 사람의 재가입을 막지 않음)
    - 회원 탈퇴 위치: 앱 첫 화면의 내 계정 → 회원 탈퇴
    - 후원 기능은 앱에서 제공하지 않음
11. **스크린샷.** iPhone 6.9인치 크기(시뮬레이터 iPhone Pro Max)로 3~5장: 방송 목록, 녹화방송 재생, 라이브 시청, 댓글. 실제 공개 서버 화면을 찍는다. 화면에 다른 사람의 개인정보가 보이지 않게 운영자가 준비한 콘텐츠로 찍는다.
12. **TestFlight는 내부 그룹(나)만 쓴다.** 외부 그룹은 만들지 않는다(결정 5). 제출 전 실기기 확인은 내부 그룹에서 끝낸다.
13. **다운로드 페이지와 README.** `/download`의 "휴대폰에서는" 절이 지금 "iPhone·Android 앱은 따로 없습니다"라고 쓴다. App Store에 공개되면 iPhone 안내를 App Store 링크로 바꾼다. 링크는 설정 값(`chzzk.mobile.ios-url`)으로 넣어, 코드는 심사 중에 미리 배포하고 공개한 날 값만 켠다. README에 iOS 배포 절차 요약과 비용(연 99달러)을 적는다.
14. **반려 대응.** 반려되면 Resolution Center의 사유를 이슈에 옮겨 적고, 코드 수정이 필요한지 설명만 필요한지 나눈다. 4.2(최소 기능)는 `SPEC-mobile-app.md` 결정 6을 따른다. 고친 뒤 다시 제출한다.

## Tech Stack

Xcode(최신 정식 버전, Apple의 최소 SDK 요건 충족), Tauri 2 iOS 빌드, App Store Connect, TestFlight, Transporter 또는 `xcrun altool`. 서버 쪽은 Spring Boot 설정 값 하나(`chzzk.mobile.ios-url`)와 다운로드 템플릿.

## Commands

```bash
cd desktop
export APPLE_DEVELOPMENT_TEAM=<팀 ID>          # 셸에서만, 커밋하지 않음
pnpm tauri ios build --export-method app-store-connect
# 결과 .ipa 를 Transporter 로 올리거나:
xcrun altool --upload-app --type ios --file <ipa 경로> --apiKey <키 ID> --apiIssuer <발급자 ID>
```

## Project Structure

```
desktop/src-tauri/tauri.ios.conf.json       → 버전 1.0.0, 빌드 번호
desktop/src-tauri/gen/apple/…/Info.plist    → ITSAppUsesNonExemptEncryption=false
desktop/src-tauri/gen/apple/…/PrivacyInfo.xcprivacy → (필요할 때만)
src/main/resources/templates/download/index.html    → iPhone 안내·링크
src/main/java/kr/devcourse/chzzk/download/…          → chzzk.mobile.ios-url 설정 바인딩
src/test/java/kr/devcourse/chzzk/DownloadPageWebTest.java
docs/release/ios.md                         → 빌드·업로드·심사 절차, 심사 메모 원문(비밀번호 제외), 반려 기록
README.md
```

## Code Style

설정 바인딩은 `DesktopDownloads`와 같은 방식이다. 절차 문서(`docs/release/ios.md`)는 다음에 같은 일을 할 사람이 그대로 따라 할 수 있게 명령과 화면 위치를 순서대로 쓴다.

## Testing Strategy

- **MockMvc:** `/download`의 iPhone 안내에 설정한 링크가 나오고, 설정이 비어 있으면 지금처럼 "브라우저로 쓰세요" 안내가 나온다.
- **TestFlight 내부 테스트(iPhone 실기기):** `SPEC-mobile-app.md` Success Criteria 3~11을 TestFlight 빌드로 다시 확인한다(시뮬레이터 빌드와 릴리스 빌드는 다를 수 있다).
- **심사 전 점검표(`docs/release/ios.md`):** 테스트 계정 로그인, 신고·차단, 탈퇴 위치, 처리방침·지원 URL 열림, 후원이 앱에 없음(앱 화면뿐 아니라 앱 안에서 여는 녹화방송 상세·라이브 시청 웹 화면에도 후원 버튼이 없음, 개인정보 라벨 "구매 내역 아니요"의 전제), 카메라·마이크 권한은 불 피우기와 영상 찍기에서만 물음, 불 피우기가 됨.

## Boundaries

- **Always:** 비밀 값(API 키, 테스트 계정 비밀번호, 인증서)은 이 Mac과 App Store Connect에만, 빌드 번호 올리기, 처리방침과 개인정보 라벨 일치, 심사 메모에 사실만.
- **Ask first:** 앱 이름·카테고리·판매 국가 변경, 심사 메모 제출, 심사 제출 버튼, 승인 뒤 출시 버튼, 반려에 대한 이의 제기.
- **Never:** 비밀 값 커밋, 심사자를 속이는 설명(예: 없는 기능을 있다고 쓰기), 심사 중 서버에서 심사 대상 기능을 끄기.

## Success Criteria

1. App Store Connect에 `im.zoek.tadaklive` 앱이 등록돼 있다.
2. 내부 TestFlight 빌드가 iPhone 실기기에 설치되고 `mobile-app` 확인 항목을 통과한다.
3. App Store 정식 심사를 통과했다.
4. **App Store 링크**로 누구나 설치할 수 있다.
5. `/download`의 iPhone 안내가 App Store 링크를 가리킨다.
6. `docs/release/ios.md`에 절차·심사 메모·반려 기록이 있고, 비밀 값은 없다.
7. README에 iOS 배포 요약과 비용이 있다.

## Out of Scope (Deferred)

- CI에서 iOS 빌드·업로드 자동화(fastlane 또는 `xcodebuild` + API 키) → 1.1 이후
- 영어 등 다른 언어 등록 정보, 다른 나라 판매 → 필요하면
- 앱 미리보기 영상 → 선택 사항
- iPad 지원 → 결정 6

## Risks

| 위험 | 영향 | 대응 |
|---|---|---|
| 정식 심사가 연말연시에 느림 | 중 | 공개 날짜를 약속하지 않고, 기다리는 동안 #89를 끝낸다 |
| 외부 베타가 없어 다른 기기에서의 문제를 늦게 앎 | 중 | 제출 전 내부 TestFlight로 점검표 전체를 Wi-Fi와 이동통신에서 확인 |
| 4.2·1.2·5.1.1(v)로 반려 | 상 | 서버 모듈 세 개로 1.2·5.1.1(v) 대응, 4.2는 `mobile-app` 결정 6 |
| 앱 이름이 이미 쓰임 | 중 | 12/13에 등록하며 확인, 대체 이름 준비 |
| 서명·프로비저닝 오류로 업로드 실패 | 중 | 12/14 내부 업로드로 일찍 발견 |
| 개인정보 매니페스트·SDK 요건 경고 | 중 | 첫 업로드 뒤 메일 확인, `gen/apple`에 추가 |
| 심사 기간에 라이브가 없어 라이브 기능을 못 봄 | 낮 | 심사 메모에 안내, 녹화방송으로 확인 |

## Decisions (2026-12-11 승인)

1. **1.0은 수동 빌드·업로드**, CI는 나중.
2. **판매 국가 대한민국, 무료, 카테고리 엔터테인먼트.**
3. **개인정보 라벨은 가정 6 표대로.**
4. **다운로드 페이지 iPhone 링크는 설정 값**(공개한 날 코드 변경 없이 켠다).
5. **외부 베타를 건너뛴다(2026-12-31).** 목표가 App Store 공개뿐이라 심사를 두 번 기다릴 이유가 없다. 대신 "12/31까지 TestFlight 공개 링크"라는 처음의 최소 기준은 내려놓는다.
6. **iPhone 송출을 1.0에 넣고, iPad는 지원하지 않는다(2026-12-31).** 송출은 `SPEC-mobile-app.md` 가정 8. iPad는 한번 지원해 출시하면 뺄 수 없어 첫 버전부터 iPhone 전용으로 낸다.

## Open Questions

1. ~~앱 이름 "타닥 라이브"를 App Store에서 쓸 수 있는지 — 12/13 등록 때 확인.~~ **해결(2026-12-18):** 쓸 수 있었다. 대체 이름 없이 "타닥 라이브"로 등록했다([#86](https://github.com/zoek1211/tadak-live/issues/86), `docs/release/ios.md` 1절). 등록이 12/13에서 12/18로 늦어졌다.
