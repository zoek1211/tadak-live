# 코딩 표준

리뷰 에이전트가 diff를 볼 때 적용하는 판단 규칙. 기계적으로 검사되는 규칙(테스트의 `./data` 사용, README 누적)은 CI가 맡으므로 여기 두지 않는다. 용어는 `GLOSSARY.md`, 되돌리기 어려운 결정은 `docs/adr/`를 따른다.

## 모듈 경계

- 패키지는 도메인 단위다: `member`, `broadcast`(녹화방송), `live`(라이브 방송), `comment`, `video`, `list`, `donation`(후원), `download`. 모바일 출시 작업으로 `legal`(처리방침·지원·약관 화면), `moderation`, `report`가 더해진다. `appclient`는 User-Agent의 앱 표시를 읽어 모든 화면의 템플릿에 싣기만 하고 어떤 도메인도 import하지 않는다(화면 표시와 로그인 유지 기본값용, 권한 판단에 쓰지 않음). `live`는 `broadcast`를 import하지 않는다.
- `member`는 `moderation`(금지어 검사)과 `appclient`(앱이면 로그인 유지, ADR 0006) 외의 패키지를 import하지 않는다(다른 도메인이 `member`를 안다). 둘 다 어떤 도메인도 import하지 않으므로 이 의존은 순환을 만들지 않는다. 회원 탈퇴 정리는 `member`가 `MemberDeleting` 이벤트를 내고 각 도메인이 같은 트랜잭션의 동기 `@EventListener`로 받는다(`SPEC-account-deletion.md` 가정 6).
- `moderation`(아래 층: 금지어 검사, 차단 저장·조회)은 어떤 도메인도 import하지 않는다. 회원은 `Long` 번호로만 다룬다. `report`(위 층: 신고·운영자 처리·이용 정지·차단 화면)는 도메인과 `moderation`을 부르고, 아무도 `report`를 import하지 않는다(`SPEC-ugc-moderation.md` Code Style).
- 방송 모듈 → 댓글 모듈 방향의 의존은 이벤트로만 흐른다(`RecordedBroadcastDeleted`, `LiveDeleted`). 방송 모듈은 `comment`를 모른다.
- 소유자 판단은 방송 모듈이 답한다("이 회원이 소유자인가"). 컨트롤러는 그 결과를 응답 코드로 바꾸기만 한다.
- 트랜잭션·이벤트 발행·파일 정리는 서비스가 맡는다. 컨트롤러는 `EntityManager`를 쓰지 않는다.

## 권한

- 모든 관리·송출 제어·작성자 전용 요청은 **서버**가 로그인과 소유자/작성자를 검사한다. 템플릿의 버튼 숨김은 편의일 뿐 검사로 치지 않는다.
- 소유자 없는 방송(회원 기능 이전 데이터)은 누구도 관리하지 못한다.
- 상태를 바꾸는 요청은 CSRF 토큰을 요구한다. 예외는 `/ws/**`와 `/donations/webhook`이다. `/ws/**`는 핸드셰이크에서 세션의 소유자를 검사하고, 웹훅은 본문을 믿지 않고 결제사 조회 API로 다시 확인한다.
- 비로그인 응답: HTML 폼 경로는 로그인 화면으로 302, 라이브·fetch(JSON) 경로는 401. 새 경로는 이 구분을 따른다.

## 오류 처리

- 서비스는 작은 도메인 예외를 던지고, `@ExceptionHandler`/`@ResponseStatus`가 응답 코드로 바꾼다. 서비스에서 `ResponseStatusException`을 던지지 않는다.
- 사용자에게 보이는 오류 문구는 한국어 한 문장으로, 무엇을 고치면 되는지 적는다.

## 화면

- 사용자가 입력한 글은 `th:text` 또는 `textContent`로만 넣는다. `th:utext`, 사용자 글을 담은 `innerHTML`은 쓰지 않는다.
- 서버 렌더링과 자바스크립트 렌더링은 같은 형식을 낸다(예: 시각 `yyyy-MM-dd HH:mm`, Asia/Seoul).
- 모든 화면은 `fragments/layout :: head`를 쓴다. 로그인한 회원에게 그린 화면이면 이 조각이 뒤로 가기로 되살아난 옛 화면을 가린다(#187). `POST /login`·`/logout` 말고 로그인을 시작하거나 끝내는 코드는 CSRF 토큰도 바꾼다(`CsrfTokenRotation`): 가리개가 그 쿠키로 로그인이 바뀐 것을 안다. 예외는 둘이다. 로그인 유지로 같은 회원을 되살릴 때(ADR 0006)와, 쿠키를 버리는 `/api/login-status`(정리를 다음 화면 요청에 미룬다).
- 회원의 DB id를 화면이나 JSON에 노출하지 않는다. 버튼 표시는 서버가 계산한 `mine` 같은 불리언으로 정한다.

## README

- README는 타닥 라이브 사용 안내다. 제출 당시 과제 README(`docs/chzzk-assignment-README.md`)는 기록이므로 고치지 않는다.
- README의 경로·응답 코드·환경변수 설명은 코드와 일치해야 한다. 리뷰어는 이번 diff가 바꾼 경로를 README와 대조한다.
