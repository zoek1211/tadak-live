# Spec: account-deletion — V1

Status: approved(2026-12-11) · 모듈 지도: `CAPABILITY-MAP-mobile.md` · 의도: `docs/intent/mobile-release.md`("심사 요건: 회원 탈퇴") · 목표: 12/16 공개 서버 배포

## Objective

로그인한 회원이 **웹 화면에서 스스로 탈퇴**한다. 앱에서는 웹 화면을 열어 같은 기능을 쓴다(지도 공통 결정 3). Apple은 계정을 만들 수 있는 앱이 **앱 안에서 계정 삭제를 시작할 수 있어야** 하고, 단순 비활성화가 아니라 실제 삭제여야 한다고 요구한다(가이드라인 5.1.1(v)).

사용자:
- **회원:** 머리글의 닉네임 → "내 정보"에서 탈퇴를 고르고, 무엇이 지워지고 무엇이 남는지 읽은 뒤 비밀번호를 넣어 탈퇴한다. 탈퇴하면 로그아웃되고 같은 아이디로 다시 로그인할 수 없다.
- **다른 회원:** 탈퇴한 사람의 방송·댓글이 사라지고, 그 사람이 보낸 후원은 "탈퇴한 회원"으로 보인다.
- **심사자:** 테스트 계정으로 탈퇴 흐름을 끝까지 해 본다.

## 지금 데이터가 회원에 어떻게 묶여 있나(2026-12-11 코드 확인)

| 데이터 | 회원과의 관계 | 지금 삭제 동작 |
|---|---|---|
| 녹화방송 `RecordedBroadcast` | `owner_id`(비어도 됨) | 소유자가 삭제하면 영상 파일도 지우고, 이벤트로 그 방송의 댓글을 지운다 |
| 라이브 방송 `LiveBroadcast` | `owner_id`(비어도 됨) | 소유자가 삭제. **방송 중이면 삭제할 수 없다**(먼저 종료) |
| 댓글 `Comment` | `author_id` **필수** | 작성자가 삭제. 방송이 지워지면 함께 지워짐 |
| 후원 `DonationOrder` | `donor_id`·`recipient_id` **둘 다 필수** | 지우는 기능 없음. 방송이 지워져도 기록은 남고 화면에서만 안 보임(GLOSSARY) |
| 로그인 세션 | Redis(클러스터 모드), 메모리(단독 모드) | 로그아웃 시 현재 세션만 끝남 |

후원 기록의 두 외래 키가 필수라서, 후원을 주고받은 회원은 **`member` 행을 물리적으로 지울 수 없다.** 이 제약이 아래 핵심 결정을 정한다.

## 가정

1. **회원 행은 지우지 않고 "알아볼 수 없게" 바꾼다(익명화).** 탈퇴하면 `member` 행을 남기되 개인정보를 모두 덮어쓴다.
   - 아이디 → `deleted-<무작위 12자>`(예: `deleted-k3x9…`, 20자 안. 원래 아이디는 다시 가입할 수 있게 비워 준다). **회원 번호를 쓰지 않는다:** 이 값이 화면(예: 관리 화면, 로그)에 보이면 DB 번호가 드러나 CODING_STANDARDS에 어긋난다. 무작위 값이 겹치면(유니크 제약 위반) 새 값으로 한 번 더 시도한다. **가입 아이디와 겹치지 않는다:** 가입 규칙이 "영문 소문자와 숫자 4~20자"(`MemberService.LOGIN_ID`)라 하이픈이 든 아이디로는 가입할 수 없다. 이 규칙이 바뀌어도 충돌하지 않도록 "`deleted-`로 시작하는 아이디로 가입할 수 없다" 테스트를 둔다.
   - 닉네임 → `탈퇴한 회원`
   - 비밀번호 해시 → BCrypt 형식이 아닌 값(어떤 비밀번호와도 맞지 않음)
   - 새 열 `deleted_at`(비어 있으면 정상 회원). `ddl-auto=update`가 열을 더한다(nullable이라 기존 행에 영향 없음).
   
   이렇게 하면 후원 기록의 외래 키가 깨지지 않고, 남는 행에는 사람을 알아볼 정보가 없다. 행을 지우고 후원 기록의 외래 키를 비우는 방법도 있지만 두 열이 필수라 스키마를 바꿔야 하고, "누가 누구에게 보냈는지"의 연결이 사라져 결제 기록으로서 의미가 줄어든다. **이 결정은 ADR(`docs/adr/0005-…`)로 남긴다.**
2. **탈퇴할 때 지우는 것과 남기는 것.**

   | 데이터 | 처리 | 이유 |
   |---|---|---|
   | 내 녹화방송(영상 파일 포함) | **삭제** | 내 얼굴·목소리가 담긴 콘텐츠. 기존 삭제 흐름을 그대로 써서 그 방송의 댓글도 함께 지워진다 |
   | 내 라이브 방송 | 방송 중이면 **먼저 종료**, 그다음 **삭제** | 기존 종료·삭제 흐름 재사용 |
   | 내가 남의 방송에 쓴 댓글 | **삭제** | 내가 쓴 글 |
   | 내가 보낸·받은 후원 기록 | **남김**, 회원은 "탈퇴한 회원"으로 보임 | 결제 기록(전자상거래법 대금결제 기록 5년). 법률 자문을 받은 판단은 아니다 |
   | 내가 보낸 후원의 메시지 | **지움**(빈 값) | 결제 기록에 꼭 필요하지 않은 내가 쓴 글 |
   | 승인 전(PENDING) 후원 주문(내가 보낸 것·받을 것) | **실패(FAILED, 사유 "회원 탈퇴")로 닫음** | 서버는 PENDING 주문만 확정하므로(`DonationService`), 탈퇴 뒤 토스 웹훅·결제창 복귀가 와도 확정되지 않는다 |
   | 내 로그인 세션(모든 기기) | **모두 끝냄** | 가정 4 |
3. **본인 확인은 비밀번호 다시 입력.** 탈퇴는 되돌릴 수 없으므로, 세션을 훔친 사람이 누르는 것만으로 탈퇴되지 않게 비밀번호를 다시 받는다. CSRF 토큰은 기존 설정대로 폼에 들어간다. 확인 문구 입력("탈퇴합니다")은 두지 않는다(비밀번호로 충분).
4. **다른 기기의 세션도 끝낸다.** 탈퇴한 회원이 다른 기기(예: 휴대폰 앱)에 로그인해 둔 세션이 남으면 그 세션으로 댓글을 쓸 수 있다. 두 가지 방법이 있다.
   - **A. 요청마다 확인하는 필터(권장):** 로그인된 요청마다 그 회원이 탈퇴했는지(`deleted_at`) 확인하고, 탈퇴했으면 세션을 끝내고 로그인 화면으로 보낸다. 단독·클러스터 모드에서 똑같이 동작한다. 로그인된 요청마다 DB 조회가 한 번 늘지만, 기본 키 조회라 가볍다.
   - **B. 세션 저장소에서 찾아 지우기:** Spring Session의 `FindByIndexNameSessionRepository`로 그 회원의 세션을 모두 지운다. 클러스터(Redis)에서는 되지만 단독 모드(메모리 세션)에는 같은 기능이 없어 두 구현이 필요하다.
   
   **A를 권한다.** 두 모드에서 한 구현이고, 탈퇴 말고도 "회원 상태가 바뀌면 세션을 끊는" 일반적인 장치가 된다.
   - 필터는 **로그인된 요청에만** 조회하고, 정적 리소스(`/css/**`, `/js/**` 등)는 건너뛴다. WebSocket 핸드셰이크(`/ws/**`)는 건너뛰지 않는다: 탈퇴한 회원의 세션으로 새 방송자 연결을 열 수 없음을 테스트로 고정한다.
   - **이미 열린 WebSocket 연결은 필터를 지나지 않는다.** 시그널링 WebSocket(`/ws/**`)에서 회원으로 동작하는 것은 방송자뿐인데, 탈퇴하면 그 회원의 라이브가 종료·삭제되어 방이 닫힌다(가정 7). 그래서 탈퇴한 회원의 열린 연결로 할 수 있는 일이 없다. 시청자 연결은 원래 비로그인으로도 열린다.
5. **화면.**
   - `GET /account`(로그인 필요): 아이디, 닉네임, 가입일, "회원 탈퇴" 링크. 머리글의 닉네임을 이 페이지 링크로 바꾼다.
   - `GET /account/delete`(로그인 필요): 지워지는 것과 남는 것(가정 2 표를 쉬운 말로), 비밀번호 입력, "탈퇴하기" 버튼.
   - `POST /account/delete`: 비밀번호가 틀리면 같은 화면에 오류를 보여 주고 아무것도 바꾸지 않는다. 맞으면 처리 후 로그아웃하고 `/?deleted`로 보내 "탈퇴했습니다" 안내를 띄운다.
   - 지원 페이지(`legal-pages`)의 "회원 탈퇴 방법"이 `/account`를 가리킨다.
   - **켜는 시점(설정 `chzzk.account.deletion-enabled`, 기본 꺼짐).** 작업마다 병합하면 바로 공개 서버에 배포된다. 방송 정리(#68)·세션 끊기(#69)가 들어가기 전에 탈퇴가 켜지면 "탈퇴했는데 방송이 남고 다른 기기는 로그인된" 중간 상태가 공개된다. 그래서 꺼져 있으면 `/account`에 탈퇴 링크를 보이지 않고 `/account/delete`는 404로 둔다. 마지막 작업(#70)에서 켠다.
   - **비밀번호 다시 입력의 시도 횟수 제한은 두지 않는다.** 지금 로그인에도 제한이 없다. 로그인과 탈퇴에 함께 적용할 제한은 Deferred.
6. **처리는 한 트랜잭션, 다른 도메인 정리는 이벤트로.** `live`·`broadcast`·`comment`·`donation`은 이미 `member`를 import한다. 그래서 `member`의 `AccountDeletionService`가 이 서비스들을 직접 부르면 `member → 도메인 → member` 순환이 생겨 CODING_STANDARDS "모듈 경계"(한 방향 의존)를 깬다. 대신 **`AccountDeletionService`는 비밀번호를 확인한 뒤 `MemberDeleting(memberId)` 이벤트를 내고, 마지막에 회원을 익명화한다.** 각 도메인은 이 이벤트를 `@EventListener`(동기, 같은 트랜잭션)로 받아 자기 데이터를 자기 서비스로 정리한다(`live`: 방송 중이면 종료 후 삭제, `broadcast`: 녹화방송 삭제, `comment`: 내 댓글 삭제, `donation`: 메시지 지우기·대기 주문 닫기, `moderation`·`report`: 신고·차단 정리). 방송→댓글 방향에서 이미 쓰는 방식이다. 리스너가 동기라 하나라도 실패하면 전부 되돌린다(`@TransactionalEventListener`를 쓰면 커밋 뒤에 돌아 되돌릴 수 없으므로 쓰지 않는다). 영상 파일 삭제는 DB 커밋 뒤에 한다(커밋 전에 지웠다가 롤백되면 파일만 사라지므로). 지금 `RecordedBroadcastService.delete`가 파일을 언제 지우는지 구현 때 확인하고, 커밋 전이면 커밋 뒤로 옮긴다. "탈퇴가 롤백되면 영상 파일이 남아 있다"를 테스트로 고정한다.
7. **방송 중인 라이브 종료는 기존 종료 경로를 쓴다.** 시청자에게 종료 알림이 가고, 클러스터 모드에서는 Redis로 다른 인스턴스에도 퍼진다(ADR 0004). **알림·Redis 전파는 커밋 뒤에 나간다:** 종료 경로는 `LiveEnded` 이벤트만 내고, 받는 쪽 `SignalingHandler.onLiveEnded`가 `@TransactionalEventListener`(기본 AFTER_COMMIT)라 탈퇴 트랜잭션이 롤백되면 알림도 나가지 않는다. 테스트로 "탈퇴가 롤백되면 종료 알림이 없다"를 고정한다.
8. **탈퇴와 결제 승인이 겹칠 때 돈이 빠져나간 채 실패로 남지 않게 한다.** 성공 리다이렉트는 토스 승인 API를 부른 뒤 조건부 갱신(`confirmIfPending`)을 하는데, 그 사이에 탈퇴가 주문을 실패로 닫으면 지금 코드는 승인된 결제를 취소하지 않고 `ALREADY_FINISHED`만 돌려준다(`DonationService.confirm`의 `updated == 0` 경로). 이때 **이 주문의 결제(응답 `orderId`가 같음)이고 리다이렉트 경로면 `cancelQuietly`로 되돌린다.** 웹훅은 ADR 0003대로 취소하지 않는다. 승인 전에 이미 닫힌 주문은 승인 API를 부르지 않으므로 결제가 확정되지 않는다(토스 결제창 인증만 된 결제는 승인 없이 만료). 테스트: "승인 직후 주문이 실패로 바뀌면 결제를 취소한다". 테스트 결제라 실제 돈은 오가지 않지만, 실결제로 바꾸기 전에 막아 둘 구멍이다.
9. **GLOSSARY에 "탈퇴"와 "탈퇴한 회원"을 더한다.** "후원"·"후원자" 정의에 탈퇴 뒤 표시를 덧붙인다.

## Tech Stack

기존 그대로: Spring Boot 4.1, Spring Security(BCrypt, CSRF), Spring Data JPA(`ddl-auto=update`), Spring Session Redis(클러스터), Thymeleaf, JUnit 5 + MockMvc, Testcontainers(클러스터 테스트). 새 의존성 없음.

## Commands

```bash
./gradlew test --tests 'kr.devcourse.chzzk.AccountDeletionWebTest'
./gradlew test                                   # 전체(클러스터 테스트는 Docker가 있을 때만)
./gradlew bootRun                                # http://localhost:8080/account
```

## Project Structure

```
src/main/java/kr/devcourse/chzzk/member/Member.java                 → deleted_at, anonymize()
src/main/java/kr/devcourse/chzzk/member/AccountController.java      → GET /account, GET·POST /account/delete
src/main/java/kr/devcourse/chzzk/member/AccountDeletionService.java → 탈퇴 처리(한 트랜잭션, MemberDeleting 발행 후 익명화)
src/main/java/kr/devcourse/chzzk/member/MemberDeleting.java         → 탈퇴 이벤트(다른 도메인이 받아 정리)
src/main/java/kr/devcourse/chzzk/live/…, broadcast/…               → MemberDeleting 리스너: 방송 종료·삭제
src/main/java/kr/devcourse/chzzk/member/DeletedMemberFilter.java    → 탈퇴한 회원의 남은 세션 끊기(가정 4 A)
src/main/java/kr/devcourse/chzzk/member/SecurityConfig.java         → /account/** 로그인 필요, 필터 등록
src/main/java/kr/devcourse/chzzk/comment/CommentService.java        → MemberDeleting 리스너: 회원의 댓글 모두 삭제
src/main/java/kr/devcourse/chzzk/donation/…                         → MemberDeleting 리스너: 보낸 후원 메시지 지우기, 대기 주문 닫기
src/main/resources/templates/member/account.html, account-delete.html
src/main/resources/templates/fragments/layout.html                  → 닉네임 → /account 링크, 탈퇴 안내
src/test/java/kr/devcourse/chzzk/AccountDeletionWebTest.java
docs/adr/0005-anonymize-member-on-deletion.md
GLOSSARY.md
```

## Code Style

```java
/**
 * 회원 탈퇴: 내 방송·댓글을 지우고, 후원 기록은 남기되 회원을 알아볼 수 없게 바꾼다(ADR 0005).
 * 다른 도메인은 member를 알므로 직접 부르지 않고 MemberDeleting 이벤트로 알린다(순환 의존 방지).
 * 각 도메인의 동기 리스너가 같은 트랜잭션 안에서 자기 데이터를 정리한다.
 */
@Service
public class AccountDeletionService {

    /**
     * 비밀번호를 다시 확인한 뒤 탈퇴시킨다. 실패하면 아무것도 바꾸지 않는다.
     *
     * @throws WrongPasswordException 비밀번호가 맞지 않음
     */
    @Transactional
    public void delete(Long memberId, String rawPassword) {
        // ... 비밀번호 확인 → events.publishEvent(new MemberDeleting(memberId)) → 회원 익명화
        // 동기 리스너라 도메인 정리 중 예외가 나면 이 트랜잭션 전체가 롤백된다.
    }
}
```

- 회원 패키지는 다른 도메인을 import하지 않는다. 다른 도메인의 데이터는 그 도메인의 `MemberDeleting` 리스너가 자기 서비스로 지운다(리포지토리를 직접 부르지 않음).
- 화면 문구는 한국어, 오류는 무엇을 하면 되는지 한 문장(CODING_STANDARDS).

## Testing Strategy

- **MockMvc(`AccountDeletionWebTest`), 테스트 먼저:**
  - 비로그인으로 `/account`, `/account/delete` → 로그인 화면으로
  - 비밀번호가 틀리면 400과 오류 문구, 회원·방송·댓글 그대로
  - 탈퇴 성공 → 로그아웃, 옛 아이디·비밀번호로 로그인 실패, 같은 아이디로 새로 가입 성공
  - 내 녹화방송·라이브 방송이 없어지고 영상 파일도 지워짐, 그 방송에 남이 쓴 댓글도 지워짐
  - 내가 남의 방송에 쓴 댓글이 없어짐
  - 내가 보낸 후원이 받은 사람의 후원 내역에 "탈퇴한 회원"으로, 메시지 없이 남음. 합계는 그대로
  - 방송 중이던 라이브가 종료된 뒤 삭제됨
  - **다른 세션:** 같은 회원으로 세션 두 개를 만들고 하나로 탈퇴하면, 다른 세션의 다음 요청이 로그인 화면으로 가고 댓글 쓰기가 막힘
  - 중간 실패(예: 테스트용으로 댓글 삭제에서 예외) 시 아무것도 바뀌지 않음
- **클러스터(Testcontainers, Docker 있을 때):** 인스턴스 A에서 탈퇴하면 인스턴스 B의 같은 회원 세션이 끊김.
- **수동:** 공개 서버에서 테스트 계정으로 탈퇴 흐름, 앱(웹 화면)에서 같은 흐름.

## Boundaries

- **Always:** 테스트 먼저, 다른 도메인 데이터는 그 서비스를 통해 지우기, 한 트랜잭션, 파일 삭제는 커밋 뒤.
- **Ask first:** 후원 기록을 지우거나 외래 키를 바꾸는 스키마 변경, 새 의존성, 기존 삭제 규칙(GLOSSARY) 변경, 운영 DB에 직접 쿼리.
- **Never:** 비밀번호 확인 없이 탈퇴, 탈퇴 뒤 개인정보(아이디·닉네임·비밀번호 해시)를 남기기, 후원 금액·합계를 바꾸기.

## Success Criteria

1. 로그인한 회원이 머리글 닉네임 → 내 정보 → 회원 탈퇴 → 비밀번호 입력으로 탈퇴할 수 있다.
2. 탈퇴 뒤 그 회원의 녹화방송(영상 파일 포함)·라이브 방송·댓글이 남지 않는다.
3. 후원 기록과 합계는 그대로이고, 탈퇴한 쪽은 "탈퇴한 회원"으로 보이며 보낸 메시지는 비어 있다.
4. `member` 행에 원래 아이디·닉네임·비밀번호 해시가 남지 않는다. 원래 아이디로 새로 가입할 수 있다.
5. 탈퇴한 회원의 다른 세션(다른 기기·다른 인스턴스)이 다음 요청에서 끊긴다.
6. 비밀번호가 틀리면 아무것도 바뀌지 않는다.
7. 앱에서 연 웹 화면으로도 같은 흐름이 된다.
8. `./gradlew test` 통과, ADR 0005와 GLOSSARY가 있다.
9. 지원 페이지와 처리방침의 탈퇴 설명이 이 동작과 같다.

## Out of Scope (Deferred)

- 탈퇴 유예 기간(예: 30일 안에 되돌리기) → V2. 지금은 즉시 탈퇴
- 관리자가 회원을 탈퇴시키는 기능 → `ugc-moderation`에서 필요하면
- 탈퇴 전 데이터 내려받기 → V2
- 탈퇴 사유 받기 → 필요 없음
- 로그인·탈퇴 비밀번호 시도 횟수 제한 → 둘에 함께 적용할 별도 작업

## Risks

| 위험 | 영향 | 대응 |
|---|---|---|
| 기존 삭제 흐름이 트랜잭션 밖에서 파일을 지워 롤백과 어긋남 | 중 | 가정 6. 구현 첫 단계에서 확인하고 커밋 뒤 삭제로 옮김 |
| 승인과 탈퇴가 겹쳐 결제는 승인됐는데 주문은 실패 | 낮(테스트 결제) | 가정 8. 리다이렉트 경로에서 이 주문의 결제면 취소 |
| 요청마다 회원 조회가 늘어 부하 증가 | 낮 | 기본 키 조회 한 번. 부하 테스트(`load.yml`) 결과가 나빠지면 짧은 캐시 |
| 탈퇴한 회원의 이름이 다른 곳(예: 캐시된 목록 응답)에 남음 | 낮 | 목록 API는 매 요청 DB에서 읽음. 구현 때 `OwnerNickname` 쓰는 곳을 확인 |
| 일정(12/16)에 비해 범위가 큼 | 중 | 다른 세션 끊기(가정 4)를 가장 마지막 작업으로 두고, 늦어지면 그 작업만 하루 미룬다 |

## Decisions (2026-12-11 승인)

1. **회원 행은 익명화하고 지우지 않는다**(가정 1, ADR 0005).
2. **지우는 것·남기는 것**(가정 2 표). 특히 내 녹화방송은 남의 댓글까지 함께 지워진다.
3. **비밀번호 다시 입력**으로 본인 확인(가정 3).
4. **다른 세션은 요청마다 확인하는 필터로 끊는다**(가정 4 A).
5. **즉시 탈퇴, 유예 없음.**

## Open Questions

없음. 아래는 기록으로 남긴다.

- ~~결정 5가지~~ → 2026-12-11 모두 승인.
- ~~녹화방송을 소유자 없는 방송으로 남길지~~ → 삭제로 확정. 탈퇴한 회원의 녹화방송을 지우지 않고 "소유자 없는 방송"으로 남기는 선택지도 있다(GLOSSARY에 이미 있는 상태). 남의 댓글을 살릴 수 있지만 내 영상이 남는다. 권장은 삭제.
