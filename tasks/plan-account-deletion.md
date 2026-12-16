# Implementation Plan: account-deletion

Source spec: `SPEC-account-deletion.md`(2026-12-11 승인) · 모듈 지도: `CAPABILITY-MAP-mobile.md` · 의도: `docs/intent/mobile-release.md`

**상태: 완료(2026-12-16). 하위 이슈 #66~#70 을 모두 마쳤고 2026-12-15 에 공개 서버에 켰다.** 작업은 GitHub Issues에서 관리한다. 부모 이슈 #65 아래 하위 이슈이고, 순서는 차단(blocked-by) 관계로 걸려 있다. 작업 내용·완료 조건은 각 이슈가 기준이다.

## Overview

"내 정보" 화면을 먼저 만들고, 탈퇴의 가장 작은 완결 흐름(비밀번호 확인 → 댓글·후원 메시지 정리 → 회원 익명화 → 로그아웃)을 세운 뒤, 내 방송 정리와 다른 세션 끊기를 붙인다. 작업마다 끝나면 탈퇴가 그 범위까지 실제로 동작한다. 모든 작업은 테스트를 먼저 쓴다. **목표: 12/16 공개 서버 배포.**

## Architecture Decisions

- **회원 익명화(ADR 0005).** `Member`에 `deletedAt`과 `anonymize()`를 둔다. 아이디 `deleted-<무작위 12자>`(정확히 20자, 회원 번호를 쓰지 않음), 닉네임 `탈퇴한 회원`, 무작위 값의 BCrypt 해시(값은 버림). 후원 기록의 외래 키는 그대로 둔다.
- **`AccountDeletionService`는 `MemberDeleting` 이벤트를 내고, 실제 삭제는 각 도메인의 동기 리스너가 한다.** 다른 도메인이 이미 `member`를 알기 때문에 회원 패키지가 그 서비스들을 부르면 순환 의존이 생긴다(스펙 가정 6). 각 도메인 서비스에 "회원의 것을 모두" 처리하는 메서드(`CommentService.deleteAllByAuthor`, 후원 메시지 지우기, 방송 정리)를 더하고 그 도메인의 `@EventListener`가 부른다.
- **한 트랜잭션, 파일 삭제는 커밋 뒤.** 3번 작업에서 `RecordedBroadcastService.delete`의 파일 삭제 시점을 확인하고, 커밋 전이면 `@TransactionalEventListener(phase = AFTER_COMMIT)` 등으로 옮긴다.
- **다른 세션 끊기는 필터(`DeletedMemberFilter`).** 로그인된 요청마다 회원의 `deletedAt`을 확인한다(정적 리소스 제외). 단독·클러스터 모드에서 같은 구현이다.
- **탈퇴 기능은 설정 `chzzk.account.deletion-enabled`(기본 꺼짐)로 숨겨 두고 #70에서 켠다.** 작업마다 병합하면 바로 배포되므로, 방송 정리·세션 끊기가 들어가기 전의 중간 상태가 공개되지 않게 한다.
- **승인 전 후원 주문은 FAILED("회원 탈퇴")로 닫는다.** 서버는 PENDING만 확정하므로 이후 웹훅이 와도 확정되지 않는다.

## Task List

| 순서 | 이슈 | 작업 | 먼저 끝나야 하는 작업 | 목표일 |
|---|---|---|---|---|
| 1 | #66 | 내 정보 화면과 머리글 닉네임 링크 | — | 12/13 |
| 2 | #67 | 탈퇴 기본 흐름: 비밀번호 확인, 댓글·후원 메시지 정리, 익명화, 로그아웃 | 1 | 12/14 |
| 3 | #68 | 내 방송 정리: 라이브 종료·삭제, 녹화방송·영상 파일 삭제 | 2 | 12/15 |
| 4 | #69 | 다른 세션 끊기 필터 | 2 | 12/15 |
| — | | **Checkpoint 로컬:** 탈퇴 전체 흐름을 브라우저로 확인 | | 12/15 |
| 5 | #70 | 문서 마무리와 배포 후 확인 | 3, 4 | 12/16 |
| — | | **Checkpoint 완료:** Success Criteria 1~9, 사용자 검토 후 Status implemented | | 12/16 |

모든 작업 라벨은 `ready-for-human`(사용자가 직접 구현, 에이전트는 힌트·리뷰).

### 1. 내 정보 화면과 머리글 닉네임 링크

- 테스트 먼저: 비로그인 `/account` → 로그인 화면, 로그인하면 아이디·닉네임·가입일·"회원 탈퇴" 링크, 머리글 닉네임이 `/account` 링크.
- Files: `member/AccountController.java`, `templates/member/account.html`, `templates/fragments/layout.html`, `member/SecurityConfig.java`(`/account/**` 로그인 필요), 테스트

### 2. 탈퇴 기본 흐름

- 로그인 시 `MemberDetailsService`는 `deletedAt`이 있는 회원을 "없는 회원"으로 다룬다. 탈퇴 회원은 비밀번호 비교 전에 걸러 낸다(익명화 해시가 어떤 비밀번호와도 맞지 않지만 이중 방어).

- 테스트 먼저: 비밀번호가 틀리면 400·오류 문구·변화 없음 / 같은 세션에서 5번째로 틀리면 세션이 끝나 로그인 화면으로, 그 세션으로 `/account` 접근 시 로그인 화면(4번째까지는 그대로 다시 입력 가능) / 성공하면 로그아웃, 옛 아이디로 로그인 실패, 같은 아이디로 새로 가입 성공, 내가 쓴 댓글 없음, 내가 보낸 후원은 "탈퇴한 회원"·메시지 없이 남고 합계 그대로 / 익명화 아이디에 회원 번호가 들어가지 않고 길이가 `loginId` 컬럼(20자)을 넘지 않음(`deleted-` + 무작위 12자) / 리스너 하나가 실패하면 전부 롤백 / 승인 직후 주문이 실패로 닫혀 있으면 리다이렉트 경로가 이 주문의 결제를 취소함(스펙 가정 8) / 중간 실패 시 변화 없음.
- 함께: ADR 0005(익명화 결정), GLOSSARY "탈퇴"·"탈퇴한 회원", "후원"·"후원자" 정의 보충. 결정 문서를 코드와 같은 PR에 둔다.
- Files: `member/Member.java`, `member/AccountDeletionService.java`, `member/AccountController.java`, `templates/member/account-delete.html`, `comment/CommentService.java`, 후원 서비스, `AccountDeletionWebTest.java`, `docs/adr/0005-anonymize-member-on-deletion.md`, `GLOSSARY.md`

### 3. 내 방송 정리

- 테스트 먼저: 탈퇴하면 내 녹화방송·라이브 방송이 없고 영상 파일도 지워짐, 그 방송에 남이 쓴 댓글도 지워짐, 방송 중이던 라이브는 종료된 뒤 삭제됨(시청자 종료 알림) / 탈퇴가 롤백되면 종료 알림이 나가지 않음(알림은 커밋 뒤, 스펙 가정 7).
- 구현 첫 단계: 녹화방송 삭제의 파일 삭제 시점 확인(Architecture Decisions).
- Files: `live/`·`broadcast/`의 `MemberDeleting` 리스너, `live/LiveBroadcastService.java`, `broadcast/RecordedBroadcastService.java`, `AccountDeletionWebTest.java`

### 4. 다른 세션 끊기 필터

- 테스트 먼저: 같은 회원 세션 두 개 중 하나로 탈퇴하면 다른 세션의 다음 요청이 로그인 화면으로 가고 댓글 쓰기가 막힘. 클러스터 테스트(Testcontainers): 인스턴스 A에서 탈퇴하면 B의 세션이 끊김(Docker 없으면 건너뜀).
- Files: `member/DeletedMemberFilter.java`, `member/SecurityConfig.java`, `AccountDeletionWebTest.java`, 클러스터 테스트

### 5. 문서 마무리와 배포 후 확인

- README 회원 기능 설명에 탈퇴 추가. 처리방침·지원 페이지(`legal-pages`)의 탈퇴 설명이 실제 동작과 같은지 확인하고 지원 페이지의 `/account` 링크를 켠다.
- 병합·자동 배포 뒤 공개 서버에서 테스트 계정으로 탈퇴 흐름 확인. 앱(웹 화면)에서의 확인은 `mobile-app` #59에서.
- Files: `README.md`, `templates/legal/support.html`

## 병렬 가능

- 3번과 4번은 서로 다른 파일이라 2번 뒤에 동시에 할 수 있다.
- `legal-pages`와 동시 진행. 둘 다 `fragments/layout.html`을 건드리므로 먼저 병합한 쪽에 맞춘다.

## Risks and Mitigations

| Risk | Impact | Mitigation |
|------|--------|------------|
| 녹화방송 파일 삭제가 커밋 전에 일어나 롤백과 어긋남 | Medium | 3번 첫 단계에서 확인, 커밋 뒤로 옮김 |
| 12/16 안에 끝나지 않음 | Medium | 4번(다른 세션 끊기)을 하루 미룰 수 있는 작업으로 둔다. 심사 제출(12/18) 전에는 끝낸다 |
| 요청마다 회원 조회로 부하 증가 | Low | 기본 키 조회 한 번. `load.yml` 결과가 나빠지면 짧은 캐시 |
| `fragments/layout.html` 충돌(`legal-pages`) | Low | 작은 PR로 먼저 병합 |
