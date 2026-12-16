# Spec: ugc-moderation — V1

Status: approved(2026-12-11) · 모듈 지도: `CAPABILITY-MAP-mobile.md` · 의도: `docs/intent/mobile-release.md`("심사 요건: 신고·차단") · 목표: 12/17 공개 서버 배포 · 함께 쓰는 것: `account-deletion` #69의 세션 끊기 필터

## Objective

라이브·녹화방송·댓글은 **사용자 생성 콘텐츠(UGC)**라서, Apple 가이드라인 1.2가 요구하는 장치를 서버(웹 화면)에 만든다. 앱은 웹 화면을 열어 같은 기능을 쓴다(지도 공통 결정 3).

Apple 1.2가 요구하는 것과 이 모듈의 대응:

| Apple 1.2 요구 | 이 모듈 |
|---|---|
| 부적절한 콘텐츠가 올라가지 않게 거르는 방법 | 금지어 필터(댓글·방송 제목·닉네임) |
| 부적절한 콘텐츠를 신고하는 방법과 빠른 대응 | 신고 + 운영자 신고 처리 화면, 24시간 안 처리 약속 |
| 괴롭히는 사용자를 차단하는 기능 | 회원 차단 |
| 공개된 연락처 | `legal-pages`의 `support@zoek.im` |
| (심사 실무) 부적절한 콘텐츠에 무관용이라는 약관에 사용자가 동의 | 이용약관 `/terms` + 가입 시 필수 동의 |

사용자:
- **회원:** 문제 있는 댓글·방송·회원을 신고하고, 보기 싫은 회원을 차단한다.
- **운영자(나):** 신고 목록을 보고 콘텐츠를 지우거나 회원 이용을 정지한다.
- **심사자:** 테스트 계정으로 신고·차단을 눌러 본다.

## 가정

1. **신고는 로그인한 회원만.** 비로그인 신고를 받으면 스팸 신고를 막을 방법이 없다. 대상은 댓글, 녹화방송, 라이브 방송, 회원. 사유는 고르기(스팸·광고, 혐오·괴롭힘, 성적인 콘텐츠, 폭력·위험, 기타) + 선택 설명(200자). 같은 회원이 같은 대상을 두 번 신고할 수 없다(DB 유일 제약). 신고당한 사람에게 누가 신고했는지 알리지 않는다.
2. **신고 버튼 위치.** 댓글마다(남의 댓글에만), 녹화방송 상세, 라이브 시청 화면, 댓글 작성자 닉네임 옆 메뉴(회원 신고·차단). 신고 화면은 별도 페이지 `GET /reports/new?type=…&id=…` → `POST /reports`. 앱 웹 화면에서도 그대로 쓰도록 자바스크립트 팝업 대신 페이지로 한다.
   **회원 DB id를 화면에 내보내지 않는다(CODING_STANDARDS).** 회원 신고·차단은 회원 번호 대신 **댓글 번호나 방송 번호**를 받는다(`type=COMMENT_AUTHOR&id=<댓글 번호>`, `type=BROADCAST_OWNER&id=<방송 번호>`). 서버가 그 댓글의 작성자·방송의 소유자를 찾는다. 차단 해제는 차단 행의 번호로 한다(회원 번호가 아님). **서버는 그 행의 차단한 회원(`blocker_id`)이 지금 로그인한 회원일 때만 지운다.** 행 번호는 차례로 늘어나는 값이라 추측할 수 있으므로, 남의 차단 행이면 404로 답하고 아무것도 바꾸지 않는다(CODING_STANDARDS "권한").
3. **차단 효과.** A가 B를 차단하면:
   - A가 보는 웹 화면에서 B의 댓글이 안 보인다(`CommentService.list`가 보는 사람 기준으로 거름).
   - A가 보는 웹 방송 목록에서 B의 방송이 안 보인다.
   - B는 A의 방송에 댓글을 쓸 수 없다.
   - **한계:** 앱의 방송 목록은 쿠키 없는 공개 API(`/api/broadcasts`)로 그리므로 누가 보는지 몰라 거를 수 없다. 1.0에서는 앱 목록에 차단한 회원의 방송이 보일 수 있다. **이 한계는 심사 메모에 사실대로 적는다**(`ios-release` Boundaries "심사자를 속이는 설명 금지"). 반려되면 1.1 범위(로그인한 사용자용 목록)를 당긴다. 차단 관리(해제)는 `/account`의 "차단한 회원" 목록에서 한다.
4. **금지어 필터.** `src/main/resources/moderation/banned-words.txt`(한 줄에 한 단어, 한국어·영어 기본 목록)를 읽어, 댓글 본문·방송 제목·닉네임을 저장하기 전에 검사한다. 대소문자와 띄어쓰기 우회를 무시하고 포함 여부로 본다. **띄어쓰기는 한 글자와 한 글자 사이의 것만 지운다**("f u c k", "씨 발"은 붙여 보고, "한강 간다"·"아저씨 발 냄새"의 공백은 남긴다). 모두 지우면 낱말 경계를 넘어 "한강간다"(강간) 같은 오탐이 생기기 때문이다(PR #100 리뷰). "씨 발놈"처럼 한쪽만 떼어 쓴 우회는 놓치며, 신고로 보완한다. 제로폭 문자 등 서식 문자는 항상 지운다. 걸리면 저장하지 않고 "사용할 수 없는 표현이 있습니다. 잘못 걸렸다면 support@zoek.im으로 알려 주세요"를 보여 준다(어느 단어인지는 보여 주지 않는다). 닉네임은 가입을 막을 수 있으므로 오탐 신고 경로를 안내 문구에 넣는다. 완벽한 필터가 아니고, 신고·운영자 처리와 함께 쓰는 첫 번째 거름망이다. 기존 데이터는 검사하지 않는다.
5. **이용약관과 동의.** `GET /terms`(이용약관): 금지 콘텐츠, **부적절한 콘텐츠와 괴롭힘에 무관용**, 신고는 24시간 안에 확인, 위반 시 콘텐츠 삭제·이용 정지. 회원가입 화면에 "이용약관에 동의합니다" **필수 체크박스**를 두고 서버가 확인한다. 기존 회원에게 다시 동의를 받지는 않는다(심사 계정은 새로 만든다). `legal-pages`의 바닥글에 "이용약관"을 더한다. 동의 시각은 저장하지 않는다(Open Questions 2).
6. **운영자.** 역할 테이블을 새로 만들지 않고, 설정 `chzzk.moderation.admins`(환경변수 `CHZZK_ADMINS`)에 **`회원 번호:로그인 아이디` 쌍**을 쉼표로 적는다(예: `CHZZK_ADMINS=12:zoe`). **번호와 아이디가 둘 다 맞아야 운영자다.**
   - 아이디만으로 판정하지 않는 이유: 가입이 열려 있고 탈퇴하면 아이디를 비워 주므로(`account-deletion` 가정 1), 운영자가 탈퇴했거나 적은 아이디가 아직 가입되지 않았으면 아무나 그 아이디로 가입해 운영자가 될 수 있다.
   - 번호만으로 판정하지 않는 이유: DB를 새로 만들거나 초기화하면 번호가 1부터 다시 매겨져, 그 번호를 받은 낯선 가입자가 운영자가 된다.
   - 쌍이면 둘 다 막힌다. 운영자가 탈퇴하면 아이디가 `deleted-…`로 바뀌어 맞지 않는다.
   - 검사는 `ModerationProperties.isAdmin(MemberPrincipal)` 한 곳. 로그인 정보(`MemberPrincipal`)에 번호와 아이디가 모두 있으므로 DB 조회 없이 비교한다. 기존 소유자 검사처럼 컨트롤러·서비스가 확인한다.
   - 설정 형식이 틀리면 조용히 "운영자 없음"이 되지 않게 **앱 기동을 실패시킨다**(그래야 신고 처리 약속이 깨진 것을 바로 안다). 빈 값은 허용(운영자 없음, 개발 기본값).
   - 이 값은 화면에 나가지 않고 설정에만 있다. 비밀 값은 아니지만 공개할 이유도 없으므로 GitHub Secrets → 배포 환경 변수로 넣는다.
7. **운영자 신고 처리 화면 `/admin/reports`.** 처리 안 된 신고를 최신순으로 보여 준다(대상 미리보기·링크, 사유, 같은 대상 신고 수). 행동은 셋:
   - **콘텐츠 삭제:** 댓글 삭제, 녹화방송 삭제(영상 파일 포함), 라이브는 종료 후 삭제. 기존 삭제 흐름을 운영자 권한으로 부른다.
   - **이용 정지:** 회원에 `suspendedAt`을 기록한다. 정지된 회원은 로그인할 수 없고, 남은 세션은 `account-deletion` #69의 필터가 끊는다(필터가 `deletedAt`과 함께 `suspendedAt`도 본다). **정지된 회원의 탈퇴:** 로그인할 수 없어 스스로 탈퇴할 수 없으므로, 지원 페이지와 처리방침에 "이용이 정지된 회원은 `support@zoek.im`으로 탈퇴를 요청하면 운영자가 처리한다"고 적는다.
   - **운영자 대리 탈퇴 화면:** `/admin/reports` 화면 아래에 "회원 대리 탈퇴" 폼(로그인 아이디 입력 + 확인 체크)을 둔다. 요청 메일에는 회원 번호가 아니라 로그인 아이디가 오므로 아이디로 찾는다. `POST /admin/members/delete`는 `report/AdminMemberController`가 받고, **이 컨트롤러가 `ModerationProperties.isAdmin`으로 먼저 검사**한 뒤 `member`의 아이디 조회 → `AccountDeletionService.execute(memberId)`를 부른다(비밀번호 검사 없는 유일한 진입점, `account-deletion` 가정 6). 정지된 회원만 대상으로 한다(정지되지 않은 회원은 스스로 탈퇴할 수 있으므로 "정지된 회원만 대리 탈퇴할 수 있습니다" 오류).
   - **요청자 확인:** 회원 정보에 이메일이 없어 메일 보낸 사람이 계정 주인인지 확실히 알 수 없다. 운영자는 닉네임과, 그 계정으로 올린 방송 제목이나 쓴 댓글 하나를 답장으로 묻고, 맞지 않거나 확신이 없으면 처리하지 않는다. 남는 위험은 Risks에 적는다. **한계:** 탈퇴하면 아이디가 풀리므로, 정지된 사람이 탈퇴를 요청한 뒤 같은 아이디로 다시 가입할 수 있다. 1.0은 이를 막지 않는다(Risks "정지 회피"와 같은 한계). **방송 중인 라이브는 기존 종료 경로(`LiveBroadcastService.end`)로 끝낸다.** 시청자 종료 알림과 클러스터의 Redis 전파가 그대로 따라오고(알림은 커밋 뒤), 방이 닫히면서 방송자의 시그널링 WebSocket도 닫힌다. **알려진 한계:** 정지된 회원이 *시청자*로 열어 둔 시그널링 WebSocket은 바로 끊지 않는다. 이 연결로는 영상만 받고 글을 쓸 수 없으며(채팅이 없고 댓글은 HTTP라 필터가 막음), 연결이 끊기면 다시 들어올 수 없다.
   - **문제 없음:** 신고만 닫는다.
   - 같은 대상의 신고는 한 번에 함께 닫힌다. 대상이 이미 지워졌으면 "이미 삭제됨"으로 보여 준다.
   - **삭제된 대상의 신고는 저절로 닫지 않는다.** 방송을 지우면 그 방송의 댓글도 지워져 댓글 신고가 "이미 삭제됨"으로 남는데, 신고당한 뒤 스스로 지운 경우도 운영자가 한 번은 보게 하려고 목록에 둔다. 대신 "이미 삭제된 신고 모두 닫기" 버튼으로 한 번에 닫는다(`POST /admin/reports/close-gone`).
   - **동시 처리:** 운영자 처리는 같은 대상의 열린 신고를 행 잠금으로 읽고 시작한다. 같은 대상을 거의 동시에 두 번 처리하면 두 번째는 기다렸다가 "이미 처리함"(404)으로 끝난다(PR #132 리뷰).
   - 운영자가 로그인하면 머리글에 처리 안 된 신고 수가 보인다.
8. **알림은 만들지 않는다.** 서버에서 메일을 보내는 수단이 없다. **외부 약속은 "24시간 안 확인" 하나만 쓴다**(약관·심사 메모). 내부 확인 주기는 여기서만 정한다: 평소 하루 한 번, 심사 기간(12/18~12/28)에는 하루 두 번 `/admin/reports`를 연다(Risks).
9. **처리방침 갱신.** 신고·차단은 새로 저장하는 개인정보다. `legal-pages`가 12/15에 먼저 배포되므로, 이 모듈이 처리방침 표에 "신고(신고한 회원·대상·사유·설명·시각)", "차단(차단한·차단된 회원·시각)", "이용 정지 시각"을 더한다. **각 항목은 그 데이터를 저장하기 시작하는 작업(#79 신고, #81 정지, #82 차단)이 같은 PR에서 더한다.** 기능보다 처리방침이 먼저 나가면 없는 기능을 말하게 되고, 나중에 나가면 알리지 않은 데이터를 저장하게 되기 때문이다. #84는 표 전체를 다시 확인만 한다.
10. **탈퇴와의 관계.** 탈퇴한 회원이 한 신고·차단은 지운다(탈퇴한 회원의 것). 탈퇴한 회원을 대상으로 한 신고는 "이미 삭제됨"으로 닫는다. `member`가 `moderation`·`report`를 부르면 순환이 생기므로, `report`가 `account-deletion`의 `MemberDeleting` 이벤트를 받아(동기 리스너, 같은 트랜잭션) 신고를 정리하고 `moderation`의 `BlockService`로 차단도 지운다. `moderation`은 이벤트 타입(`member` 패키지)도 import하지 않는다. `member`는 `moderation`(금지어)만 알고 `report`는 모른다. 정지 확인(`suspendedAt`)과 가입 시 약관 확인은 `member` 자기 데이터라 순환이 없다.

## Tech Stack

기존 그대로: Spring Boot 4.1, Spring Security, Spring Data JPA(`ddl-auto=update`로 새 테이블 `report`, `member_block`, `member.suspended_at`), Thymeleaf, JUnit 5 + MockMvc. 새 의존성 없음.

## Commands

```bash
./gradlew test --tests 'kr.devcourse.chzzk.ModerationWebTest'
./gradlew test
# 로컬 H2에서 운영자로 쓸 계정을 가입한 뒤 그 회원 번호를 넣는다(1을 그대로 쓰면 DB를 초기화할 때 처음 가입한 사람이 운영자가 된다)
CHZZK_ADMINS=<내 회원 번호>:<내 아이디> ./gradlew bootRun   # http://localhost:8080/admin/reports
```

## Project Structure

```
src/main/java/kr/devcourse/chzzk/moderation/   → 아래 층(어떤 도메인도 import하지 않음. member도 모름)
  MemberBlock.java, MemberBlockRepository.java, BlockService.java → 차단 저장·조회(회원은 Long 번호로만 들고 Member 타입을 import하지 않음)
  BannedWords.java                     → 금지어 목록 읽기·검사
src/main/java/kr/devcourse/chzzk/report/       → 위 층(comment·broadcast·live·member·moderation을 앎)
  Report.java, ReportRepository.java, ReportService.java, ReportController.java   → 신고
  BlockController.java                 → 차단·해제 화면(댓글·방송 번호를 회원 번호로 바꾸는 일은 이 층이 함)
  MemberDeletingListener.java          → 탈퇴 시 신고·차단 정리(moderation의 BlockService를 부름)
  ModerationProperties.java            → chzzk.moderation.admins(번호:아이디 쌍), isAdmin(MemberPrincipal)
  AdminReportController.java           → /admin/reports, 처리 행동
  AdminMemberController.java           → POST /admin/members/delete(정지된 회원 대리 탈퇴, isAdmin 검사 후 execute)
src/main/java/kr/devcourse/chzzk/member/…   → suspendedAt, 로그인 거부, 가입 시 약관 동의 확인, 필터가 정지도 확인
src/main/java/kr/devcourse/chzzk/comment/CommentService.java → 보는 사람 기준 차단 거르기, 금지어 검사, 차단당한 회원의 댓글 쓰기 거부
src/main/java/kr/devcourse/chzzk/broadcast/…, live/…        → 제목 금지어 검사, 운영자 삭제
src/main/resources/moderation/banned-words.txt
src/main/resources/templates/moderation/report-new.html, admin-reports.html
src/main/resources/templates/legal/terms.html              → 이용약관(legal 패키지 컨트롤러에 GET /terms 추가)
src/main/resources/templates/legal/privacy.html            → 신고·차단 항목 추가
src/main/resources/templates/fragments/comments.html, layout.html, member/signup.html, member/account.html
src/test/java/kr/devcourse/chzzk/ModerationWebTest.java
GLOSSARY.md                                                → 신고, 차단, 이용 정지, 운영자
```

## Code Style

```java
/**
 * 차단: 회원이 다른 회원을 차단한다. 차단은 보는 사람 기준이라 화면을 그릴 때 거르고, 데이터는 지우지 않는다.
 */
@Service
public class BlockService {

    /** 보는 사람(viewerId)이 차단한 회원 번호들. 비로그인이면 빈 집합(거르지 않음). */
    @Transactional(readOnly = true)
    public Set<Long> blockedBy(Long viewerId) {
        if (viewerId == null) {
            return Set.of();
        }
        return blocks.findBlockedIds(viewerId);
    }
}
```

- **의존은 한 방향(CODING_STANDARDS "모듈 경계").** 패키지를 둘로 나눈다.
  - `moderation`(아래 층): 금지어 검사와 차단 저장·조회. `comment`·`broadcast`·`live`·`member`가 이 층을 부른다(닉네임·댓글 금지어 검사, "내가 차단한 회원 번호" 조회). **이 층은 어떤 도메인도 import하지 않는다.** `member`도 모른다: `member → moderation`(가입 시 금지어)이 있으므로 `moderation → member`가 생기면 순환이다. 그래서 `MemberBlock`은 회원을 `Long` 번호로만 들고, 현재 회원 확인(`MemberPrincipal`)이나 댓글·방송 번호 → 회원 번호 변환이 필요한 차단 화면은 위 층에 둔다.
  - `report`(위 층): 신고·운영자 처리·이용 정지·차단 화면·탈퇴 정리 리스너. 이 층이 `comment`·`broadcast`·`live`·`member`·`moderation`을 부른다. 아래 층과 도메인들은 `report`를 모른다.
  - 결과 방향: `comment`·`broadcast`·`live`·`member` → `moderation`, `report` → 모두. 순환 없음.
- 운영자 삭제는 각 도메인 서비스의 "운영자 삭제" 메서드를 부른다. 방송 삭제 → 댓글 삭제는 지금처럼 이벤트(`RecordedBroadcastDeleted`, `LiveDeleted`)로 흐르고, 방송 모듈은 `comment`를 모르는 채로 둔다. "운영자면 소유자가 아니어도 지울 수 있다"는 판단은 방송 모듈 메서드가 답한다.
- 운영자 검사는 `ModerationProperties.isAdmin(MemberPrincipal)` 한 곳(번호·아이디 쌍 비교, DB 조회 없음).

## Testing Strategy

- **MockMvc(`ModerationWebTest`), 테스트 먼저:**
  - 신고: 비로그인 → 로그인 화면, 댓글·녹화방송·라이브·회원 신고 성공, 같은 대상 두 번 → 안내, 자기 콘텐츠 신고 불가
  - 차단: 차단하면 차단한 사람 화면에서 그 회원의 댓글·방송(웹 목록)이 안 보임, 다른 사람 화면에는 보임, 차단당한 회원은 차단한 사람의 방송에 댓글을 못 씀, 해제하면 다시 보임
  - 금지어: 댓글·제목·닉네임에 목록 단어(대소문자·공백 섞어도) → 저장 안 됨, 안내 문구
  - 약관: 동의 체크 없이 가입 → 거부, `/terms` 200, 바닥글에 링크
  - 대리 탈퇴: 비로그인 `POST /admin/members/delete` → 로그인 화면 302, 운영자 아님 → 403·회원 그대로, 정지 안 된 회원 → 오류·그대로, 정지된 회원 → 탈퇴 처리(익명화·방송·댓글 정리)
  - 운영자: 비로그인이면 `/admin/reports` 로그인 화면으로 302, 로그인했지만 운영자가 아니면 403, 운영자는 목록·삭제·정지·문제 없음, 정지된 회원은 로그인 실패·남은 세션 끊김·새 WebSocket 핸드셰이크(`/ws/**`) 거부·방송 중이던 라이브 종료(시청자 종료 알림), 같은 대상 신고가 함께 닫힘
  - 탈퇴: 탈퇴한 회원의 신고·차단이 지워짐
- **수동:** 공개 서버에서 테스트 계정 두 개로 신고 → 운영자 처리, 차단, 앱 웹 화면에서 같은 흐름.

## Boundaries

- **Always:** 테스트 먼저, 신고자 비공개, 운영자 검사 한 곳, 처리방침에 새 저장 항목 반영.
- **승인된 운영 DB 조회(예외):** 운영자 회원 번호는 화면에 내지 않으므로, 운영자 계정을 가입한 직후 DB에서 `member` 번호를 한 번 조회해 `CHZZK_ADMINS`에 넣는다. 드문 이용 정지 해제도 같은 예외로 DB에서 한다. 두 경우 외의 운영 DB 직접 쿼리는 여전히 Ask first(`account-deletion` Boundaries). 절차는 README 운영자 설정에 적는다(#84). **DB를 새로 만들거나 초기화하면 번호가 1부터 다시 매겨지므로**, 그때마다 `CHZZK_ADMINS`가 여전히 내 계정을 가리키는지 다시 확인한다(그대로 두면 엉뚱한 사람이 운영자가 된다).
- **Ask first:** 역할 테이블·권한 체계 도입, 외부 콘텐츠 검사 서비스(AI 필터 등), 메일 발송 수단 추가, 기존 데이터 일괄 검사.
- **Never:** 신고자를 신고당한 사람에게 노출, 운영자 회원 번호를 저장소에 커밋, 금지어에 걸린 단어를 사용자에게 그대로 보여 주기(우회 학습).

## Success Criteria

1. 로그인한 회원이 남의 댓글·녹화방송·라이브·회원을 신고할 수 있다.
2. 회원을 차단하면 그 회원의 댓글이 웹 화면에서 안 보이고, 그 회원은 내 방송에 댓글을 쓸 수 없다. `/account`에서 해제할 수 있다.
3. 금지어가 들어간 댓글·방송 제목·닉네임은 저장되지 않는다.
4. 새로 가입하려면 이용약관(무관용 조항 포함)에 동의해야 한다.
5. 운영자가 `/admin/reports`에서 신고를 보고 콘텐츠 삭제·이용 정지·문제 없음으로 처리할 수 있고, 비로그인은 로그인 화면으로 302, 운영자가 아니면 403.
6. 정지된 회원은 로그인할 수 없고 남은 세션이 끊기며, 방송 중이던 라이브는 종료된다.
7. 처리방침에 신고·차단·정지 항목이 있다.
8. 앱에서 연 웹 화면으로도 신고·차단이 된다.
9. `./gradlew test` 통과, GLOSSARY 갱신.

## Out of Scope (Deferred)

- 앱 방송 목록에서 차단한 회원 거르기 → 1.1(로그인한 사용자용 목록 API 필요)
- 라이브 채팅·라이브 화면 자체의 실시간 필터 → 라이브 영상은 P2P라 서버가 보지 못한다. 신고로 대응
- 신고 알림 메일 → 메일 발송 수단이 생기면
- 이용 정지 해제 화면 → 운영자가 드물게 DB에서. 필요하면 V2
- 자동 숨김(신고 N건이면 자동 숨김) → V2

## Risks

| 위험 | 영향 | 대응 |
|---|---|---|
| 범위가 커서 12/17을 넘김 | 상 | 작업을 "심사에 꼭 필요한 순서"로 쪼갬: 약관 동의 → 신고 → 운영자 처리 → 차단 → 금지어. 금지어가 가장 늦게 가도 신고·차단은 먼저 배포 |
| 앱 목록에 차단한 회원의 방송이 보여 심사에서 지적 | 중 | 심사 메모에 "차단은 댓글·웹 목록·댓글 쓰기에 적용, 앱의 방송 목록은 다음 버전"을 사실대로 적는다. 반려되면 1.1 범위를 당김 |
| 운영자가 24시간 안에 확인하지 못함 | 중 | 가정 8의 확인 주기. 머리글 신고 수 표시 |
| 정지된 회원이 새 계정으로 다시 가입(정지 회피) | 낮 | 1.0은 계정 단위 정지만 한다. 심사 메모에 사실대로 적고, 반복되면 가입 제한(V2)을 검토 |
| 남이 정지된 회원 행세를 하며 대리 탈퇴를 요청 | 낮 | 정지된 회원만 대상이라 범위가 좁다. 닉네임·올린 콘텐츠로 확인하고 의심되면 거절. 완전한 본인 확인은 불가능(알려진 한계) |
| 금지어 오탐(정상 단어가 걸림) | 낮 | 목록을 짧게 시작하고, 걸린 사례를 보고 조정 |
| `account-deletion` #69 필터가 늦어짐 | 중 | 정지 작업을 #69 뒤에 둠(차단 관계) |

## Decisions (2026-12-11 승인)

1. **운영자는 설정의 `회원 번호:로그인 아이디` 쌍 목록**(`CHZZK_ADMINS`, 역할 테이블 없음). 2026-12-11 리뷰 반영: 아이디만이면 가로채기, 번호만이면 DB 초기화 때 넘어가므로 둘 다 맞아야 한다.
2. **신고는 로그인한 회원만, 페이지 방식.**
3. **차단은 댓글·웹 목록·댓글 쓰기에 적용, 앱 목록은 1.1.**
4. **금지어 필터는 파일 목록 + 포함 검사.**
5. **이용약관을 이 모듈에서 만들고 가입 시 필수 동의.** (`legal-pages`에서 미뤘던 이용약관을 심사 요건 때문에 당김)
6. **이용 정지 포함**(탈퇴용 필터를 재사용해 비용이 작음).

## Open Questions

1. ~~약관 동의 시각을 저장할지~~ → 2026-12-11 권장안으로 정함: **저장하지 않는다.** 가입한 회원은 모두 동의했으므로 가입 시각으로 대신한다. 약관이 바뀌어 다시 동의를 받아야 할 때 저장을 시작한다.
