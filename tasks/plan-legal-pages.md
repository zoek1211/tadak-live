# Implementation Plan: legal-pages

Source spec: `SPEC-legal-pages.md`(2026-12-11 승인) · 모듈 지도: `CAPABILITY-MAP-mobile.md` · 의도: `docs/intent/mobile-release.md`

**상태: 완료(2026-12-12).** #62(#93), #63(#94) 병합·배포, #64 배포 확인과 사용자 검토 완료. 작업은 GitHub Issues에서 관리한다. 부모 이슈 #61 아래 하위 이슈이고, 순서는 차단(blocked-by) 관계로 걸려 있다. 작업 내용·완료 조건은 각 이슈가 기준이다.

## Overview

새 `legal` 패키지에 `/privacy`·`/support` 페이지를 먼저 세우고, 바닥글과 회원가입 안내로 모든 화면에서 닿게 한 뒤, 문서와 배포 확인으로 닫는다. 작은 모듈이라 작업 세 개다. 모든 작업은 테스트를 먼저 쓴다. **목표: 12/15 공개 서버 배포.**

## Architecture Decisions

- **연락처·시행일은 `LegalProperties`(설정 `chzzk.legal.*`) 바인딩.** 기본값을 `application.properties`에 둔다(`support@zoek.im`은 공개 주소라 비밀 값이 아니다). 환경변수로 바꿀 수 있고 `.env.example`에 주석으로 적는다. `download-page`의 `chzzk.desktop.download-base`와 같은 방식이라 배포 설정은 바꾸지 않는다.
- **처리방침 본문은 템플릿에 둔다.** 내용이 코드와 어긋나지 않게, 1번 작업에서 스펙 가정 2의 표를 엔티티와 다시 대조한다.
- **지원 페이지의 탈퇴·신고 링크 주소는 지금 정한다**(`/account`, 각 화면의 "신고"). 배포 순서상 `account-deletion`(12/16)이 이 모듈(12/15)보다 늦으므로, **탈퇴 문구는 `chzzk.account.deletion-enabled` 플래그를 따른다**(스펙 가정 4): 꺼져 있으면 "탈퇴 기능 준비 중, 그동안은 `support@zoek.im`으로 요청", 켜지면 `/account` 안내. 두 상태를 `LegalPagesWebTest`에서 확인한다. 신고 안내도 `ugc-moderation` 배포 전에는 이메일 안내만 둔다.

## Task List

| 순서 | 이슈 | 작업 | 먼저 끝나야 하는 작업 | 목표일 |
|---|---|---|---|---|
| 1 | #62 | 처리방침·지원 페이지 | — | 12/13 |
| 2 | #63 | 바닥글과 회원가입 화면 안내 | 1 | 12/14 |
| — | | **Checkpoint 로컬:** 두 페이지와 바닥글을 휴대폰 너비에서 확인 | | 12/14 |
| 3 | #64 | README·.env.example와 배포 후 확인 | 1, 2 | 12/15 |
| — | | **Checkpoint 완료:** Success Criteria 1~7, 사용자 검토 후 Status implemented | | 12/15 |

모든 작업 라벨은 `ready-for-agent`(일정이 빠듯해 화면·문서 작업은 에이전트가 구현하고 사용자가 PR을 리뷰한다. 2026-12-11 나눔).

### 1. 처리방침·지원 페이지

- 테스트 먼저(`LegalPagesWebTest`): 비로그인 200, 처리방침의 필수 항목(수집 항목, 목적, 보유 기간, 위탁 토스페이먼츠, 국외 이전 싱가포르·Oracle, 이용자 권리, 연락 이메일, 시행일), 지원 페이지의 이메일·처리방침 링크, 설정 값을 바꾸면 이메일이 바뀜.
- 구현 전에 스펙 가정 2의 표를 엔티티(`Member`, `RecordedBroadcast`, `LiveBroadcast`, `Comment`, `DonationOrder`)와 대조하고, 다르면 사용자에게 묻는다.
- Files: `legal/LegalController.java`, `legal/LegalProperties.java`, `templates/legal/privacy.html`, `templates/legal/support.html`, `application.properties`, `LegalPagesWebTest.java`

### 2. 바닥글과 회원가입 화면 안내

- 테스트 먼저: 아무 화면(`/`)의 바닥글에 두 링크, 회원가입 화면에 처리방침 링크와 안내 문장.
- Files: `templates/fragments/layout.html`, `templates/member/signup.html`, `static/css/app.css`, 기존 화면 테스트(바닥글 때문에 HTML 비교가 깨지면 맞춤)

### 3. README·.env.example와 배포 후 확인

- README 공개 주소 표에 두 페이지, `.env.example`에 `CHZZK_LEGAL_CONTACT_EMAIL` 주석.
- 병합·자동 배포 뒤 `https://tadak.zoek.im/privacy`·`/support` 확인, `support@zoek.im`으로 테스트 메일이 개인 메일에 오는지 확인(사용자).
- Files: `README.md`, `.env.example`

## 병렬 가능

- 이 모듈은 순서대로 한다(같은 템플릿·CSS).
- `account-deletion`과는 동시에 할 수 있다. 둘 다 `fragments/layout.html`을 건드리므로(바닥글 / 머리글 닉네임 링크) 먼저 병합한 쪽에 맞춰 다른 쪽이 충돌을 푼다.

## Risks and Mitigations

| Risk | Impact | Mitigation |
|------|--------|------------|
| 처리방침 내용이 코드와 다름 | Medium | 1번 작업에서 엔티티와 대조, 표에 근거 코드 |
| `support@zoek.im` 설정이 늦어짐 | Low | 페이지는 주소만 보여 주므로 배포는 진행. 메일 수신 확인만 3번에서 |
| 바닥글 추가로 기존 화면 테스트가 깨짐 | Low | 2번 작업에서 함께 맞춤 |
