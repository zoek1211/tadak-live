# Implementation Plan: ugc-moderation

Source spec: `SPEC-ugc-moderation.md`(2026-12-11 승인) · 모듈 지도: `CAPABILITY-MAP-mobile.md` · 의도: `docs/intent/mobile-release.md`

**상태: 계획(2026-12-11).** 작업은 GitHub Issues에서 관리한다. 부모 이슈 #77 아래 하위 이슈이고, 순서는 차단(blocked-by) 관계로 걸려 있다. 작업 내용·완료 조건은 각 이슈가 기준이다.

## Overview

스펙 Risks의 "심사에 꼭 필요한 순서"대로 쪼갠다: 이용약관 동의 → 신고 → 운영자 처리 → 이용 정지 → 차단 → 금지어 → 마무리. 앞 작업만 배포돼도 심사 요건의 큰 부분이 채워지도록, 작업마다 병합·배포할 수 있게 만든다. 모든 작업은 테스트를 먼저 쓴다. **목표: 12/17 공개 서버 배포.**

## Architecture Decisions

- **패키지 두 층(의존은 한 방향).** `moderation`(아래 층: 금지어 `BannedWords`, 차단 저장 `MemberBlock`·`BlockService`)은 어떤 도메인도 import하지 않는다(`member` 포함, 회원은 `Long` 번호로만). `report`(위 층: 신고 `Report`, 운영자 처리, `ModerationProperties`)가 도메인 서비스와 `moderation`을 부른다. 운영자 삭제는 각 도메인 서비스의 운영자 메서드로, 방송 → 댓글은 지금처럼 이벤트로.
- **운영자 검사는 `ModerationProperties.isAdmin(MemberPrincipal)` 한 곳.** 설정 `chzzk.moderation.admins`(**회원 번호:로그인 아이디** 쌍, 둘 다 맞아야 운영자, 로그인 정보에 둘 다 있어 DB 조회 없음, GitHub Secrets → 배포 환경 변수). 로그인 아이디로 판정하면 탈퇴·미가입 아이디를 가로챌 수 있다.
- **회원 DB id를 화면에 내보내지 않는다.** 회원 신고·차단은 댓글·방송 번호로 받고 서버가 작성자·소유자를 찾는다. 차단 해제는 차단 행 번호로.
- **이용 정지는 `account-deletion` #69의 필터를 넓힌다.** 필터가 `deletedAt`과 함께 `suspendedAt`도 본다. 로그인 거부는 `MemberDetailsService`에서.
- **차단은 보는 사람 기준 거르기.** `CommentService.list`와 웹 목록이 `BlockService.blockedBy(viewerId)`로 거른다. 데이터는 지우지 않는다.
- **이용약관은 `legal` 패키지의 `LegalController`에 `GET /terms`를 더한다**(처리방침·지원과 같은 곳).

## Task List

| 순서 | 이슈 | 작업 | 먼저 끝나야 하는 작업 | 목표일 |
|---|---|---|---|---|
| 1 | #78 | 이용약관과 가입 시 필수 동의 | `legal-pages` #63 | 12/14 |
| 2 | #79 | 신고 | `account-deletion` #67(`MemberDeleting` 이벤트) | 12/15 |
| 3 | #80 | 운영자 신고 처리 화면 | 2 | 12/16 |
| 4 | #81 | 이용 정지 | 3, `account-deletion` #69 | 12/16 |
| 5 | #82 | 회원 차단 | `account-deletion` #66, #67 | 12/16 |
| 6 | #83 | 금지어 필터 | — | 12/17 |
| — | | **Checkpoint 로컬:** 테스트 계정 두 개로 신고 → 운영자 처리, 차단, 금지어 | | 12/17 |
| 7 | #84 | 마무리: 처리방침 갱신, 탈퇴 연계, GLOSSARY, README, 배포 후 확인 | 1~6, `account-deletion` #67 | 12/17 |
| — | | **Checkpoint 완료:** Success Criteria 1~9, 사용자 검토 후 Status implemented | | 12/17 |

#78·#83은 `ready-for-agent`(약관 화면·금지어 필터는 에이전트가 구현). 나머지는 `ready-for-human`(사용자가 직접 구현, 에이전트는 힌트·리뷰). 2026-12-11 나눔.

### 1. 이용약관과 가입 시 필수 동의
- 테스트 먼저: `/terms` 200(금지 콘텐츠, 무관용, 24시간 확인, 위반 시 삭제·정지), 동의 체크 없이 가입 거부, 체크하면 가입, 바닥글에 "이용약관".
- Files: `legal/LegalController.java`, `templates/legal/terms.html`, `templates/member/signup.html`, `member/AuthController.java`(동의 확인), `templates/fragments/layout.html`, 테스트

### 2. 신고
- 테스트 먼저: 비로그인 → 로그인 화면, 댓글·녹화방송·라이브·회원 신고 성공, 같은 대상 두 번 → 안내, 자기 콘텐츠 신고 불가.
- Files: `report/Report.java`·`ReportRepository.java`·`ReportService.java`·`ReportController.java`, `templates/moderation/report-new.html`, `templates/fragments/comments.html`, 녹화방송 상세·라이브 시청 템플릿(신고 버튼), `report/MemberDeletingListener.java`(탈퇴한 회원의 신고 정리·탈퇴 회원 대상 신고 닫기), `ModerationWebTest.java`

### 3. 운영자 신고 처리 화면
- 테스트 먼저: 비로그인 → 로그인 화면 302, 운영자 아님 → 403, 운영자는 처리 안 된 신고 목록·같은 대상 신고 수, 콘텐츠 삭제(댓글·녹화방송·라이브 종료 후 삭제), 문제 없음, 같은 대상 신고 함께 닫힘, 이미 지워진 대상은 "이미 삭제됨", 운영자 머리글에 신고 수.
- Files: `report/ModerationProperties.java`, `report/AdminReportController.java`, `templates/moderation/admin-reports.html`, 각 도메인 서비스의 운영자 삭제 메서드, `templates/fragments/layout.html`, 테스트

### 4. 이용 정지
- 테스트 먼저: 운영자가 정지하면 그 회원은 로그인 실패, 남은 세션 끊김, 방송 중이던 라이브는 기존 종료 경로로 끝남(시청자 종료 알림), 정지 안 된 회원은 그대로.
- Files: `member/Member.java`(`suspendedAt`), `member/MemberDetailsService.java`, `member/DeletedMemberFilter.java`(정지도 확인), `report/AdminReportController.java`, `live/LiveBroadcastService.java`(종료 경로 재사용), 테스트

### 5. 회원 차단
- 테스트 먼저: 차단하면 차단한 사람 화면에서 그 회원의 댓글·웹 목록 방송이 안 보임, 다른 사람 화면엔 보임, 차단당한 회원은 차단한 사람의 방송에 댓글 못 씀, `/account`에서 해제하면 다시 보임.
- Files: `moderation/MemberBlock.java`·`MemberBlockRepository.java`·`BlockService.java`, `report/BlockController.java`, `report/MemberDeletingListener.java`(탈퇴 시 차단 행 정리를 이 작업에서 함께), `comment/CommentService.java`, 웹 목록 컨트롤러, `templates/fragments/comments.html`, `templates/member/account.html`, 테스트

### 6. 금지어 필터
- 테스트 먼저: 댓글·녹화방송 제목·라이브 제목·닉네임에 목록 단어(대소문자·공백 섞어도) → 저장 안 됨, 어느 단어인지 보여 주지 않는 안내.
- Files: `moderation/BannedWords.java`, `resources/moderation/banned-words.txt`, 댓글·방송·회원가입 서비스, 테스트

### 7. 마무리
- 처리방침의 신고·차단·정지 항목 확인(각 기능 작업 #79·#81·#82가 같은 PR에서 더함, 스펙 가정 9), 탈퇴 정리 리스너가 #79·#82에 들어갔는지 확인(새 데이터를 만드는 작업이 그 데이터의 탈퇴 정리도 같이 넣는다: 탈퇴는 12/16에 켜지는데 #84는 12/17이라, 여기 미루면 그 사이 탈퇴한 회원의 신고·차단 행이 남는다), 지원 페이지·처리방침에 정지 회원의 탈퇴 요청 방법, 운영자 대리 탈퇴(`report/AdminMemberController`, `POST /admin/members/delete`, 정지된 회원만), GLOSSARY(신고·차단·이용 정지·운영자), README(운영자 설정·신고 처리 방법), 배포 설정에 `CHZZK_ADMINS`(GitHub Secrets).
- 병합·배포 뒤 공개 서버에서 테스트 계정 두 개로 확인.
- Files: `templates/legal/privacy.html`, `GLOSSARY.md`, `README.md`, 배포 설정(`deploy/`·`k8s/` 중 환경 변수 넣는 곳), 테스트

## 병렬 가능

- 2(신고), 5(차단), 6(금지어)은 서로 다른 파일이 많아 동시에 할 수 있다. 다만 `templates/fragments/comments.html`을 2·5가 함께 건드리므로 먼저 병합한 쪽에 맞춘다.
- `legal-pages`·`account-deletion`과 `layout.html`·`account.html`·`signup.html`을 함께 건드린다. 작은 PR로 자주 병합한다.

## Risks and Mitigations

| Risk | Impact | Mitigation |
|------|--------|------------|
| 범위가 커서 12/17을 넘김 | High | 순서가 곧 우선순위. 1~4가 배포되면 심사 요건의 핵심(약관·신고·처리·정지)이 채워진다. 6(금지어)이 가장 늦어도 됨 |
| `account-deletion` #69가 늦어 4번이 막힘 | Medium | 4번은 #69 바로 뒤. #69가 밀리면 4번도 같이 밀리고, 외부 베타 심사 제출(12/18) 전까지 끝낸다 |
| 같은 템플릿을 여러 작업이 건드려 충돌 | Medium | 작업마다 작은 PR, 먼저 병합한 쪽에 맞춤 |
