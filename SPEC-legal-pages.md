# Spec: legal-pages — V1

Status: implemented(2026-12-12, #93·#94, 사용자 검토·메일 수신 확인) · 모듈 지도: `CAPABILITY-MAP-mobile.md` · 의도: `docs/intent/mobile-release.md`("심사 요건: 개인정보처리방침") · 목표: 12/15 공개 서버 배포

## Objective

공개 서버에 **개인정보처리방침(`/privacy`)**과 **지원(`/support`)** 페이지를 둔다. 두 주소는 App Store Connect의 "개인정보 처리방침 URL"·"지원 URL" 칸에 넣고, 원스토어 등 다른 스토어에도 같은 주소를 쓴다. 모든 화면 바닥글과 회원가입 화면에서 이 페이지로 갈 수 있게 한다.

사용자:
- **방문자·회원(비로그인 포함):** 어떤 정보가 왜 저장되고 언제 지워지는지, 문의·신고·탈퇴는 어디서 하는지 안다.
- **심사자(Apple 등):** 등록 정보의 URL을 열어 방침과 연락 방법을 확인한다.

## 가정

1. **백엔드 안 Thymeleaf 페이지.** `download-page`처럼 기존 `fragments/layout`을 쓰는 템플릿이다. 비로그인 공개다(보안 설정은 이미 `anyRequest().permitAll()`). 새 패키지 `legal`에 `LegalController` 하나를 둔다.
2. **처리방침 내용은 지금 코드가 실제로 저장하는 것만 적는다.** 2026-12-11 코드 확인 기준이다.

   | 항목 | 저장하는 것 | 근거 |
   |---|---|---|
   | 회원 | 아이디, 비밀번호 해시(BCrypt, 원문 저장 안 함), 닉네임, 가입 시각 | `Member` |
   | 방송 | 녹화방송 제목·영상 파일(서버 디스크)·영상 주소, 라이브 방송 제목·방송 시각 | `RecordedBroadcast`, `LiveBroadcast` |
   | 라이브 영상·음성 | **서버에 저장하지 않는다.** 기기끼리 직접(WebRTC P2P) 오가고 서버는 연결 정보만 중계 | ADR 0001 |
   | 댓글 | 본문, 작성 시각, 작성자 | `Comment` |
   | 후원 | 주문 번호, 결제 키, 금액, 메시지, 상태·실패 사유, 후원한 회원, 받은 회원, 주문·승인 시각 | `DonationOrder` |
   | 로그인 상태 | 세션 쿠키(`JSESSIONID`), CSRF 쿠키(`XSRF-TOKEN`). 세션은 단독 모드에서는 서버 메모리, 클러스터 모드에서는 Redis에 저장. 로그인 유지 쿠키(`remember-me`, 30일)와 서버의 토큰 해시·회원·만료 시각(ADR 0006) | `SecurityConfig`, `RememberedLogin`, `application-cluster.properties` |
   | 접속 기록 | 요청별 접속 로그(access log)를 따로 설정하지 않는다. Caddy·앱의 실행 로그(오류 등)는 남을 수 있다 | `deploy/vm/Caddyfile`(`log` 지시어 없음) |

   **구현 전에 다시 확인한다.** 처리방침은 사실과 달라지면 그 자체가 문제가 된다. 그래서 구현 이슈에서 위 표를 코드와 한 번 더 대조한다.
3. **처리 위탁과 국외 이전을 밝힌다.**
   - **Oracle Cloud(서버 호스팅):** 서버가 **싱가포르 리전**에 있다(README "서버"). 회원 정보가 국외(싱가포르)에 저장되므로 이전 국가, 이전 항목, 이전 방법(네트워크), 보유 기간을 적는다.
   - **토스페이먼츠(결제):** 후원 결제 처리. 지금은 **테스트 결제**라 실제 결제 수단 정보가 오가지 않는다는 점도 적는다.
   - Cloudflare는 DNS만 쓸 때는 트래픽을 거치지 않으므로(프록시 끔) 위탁 대상이 아니다. **TURN 중계를 켜면(#113, ADR 0007)** 라이브 영상·음성이 암호화된 채 Cloudflare를 거칠 수 있어 위탁·국외 이전·외부 서비스 연결에 적는다. 문구는 TURN 키 설정(`live.TurnSettings`)을 따라 켜지고 꺼진다.
4. **보유 기간.**
   - 탈퇴하면 바로 처리한다. 범위는 `account-deletion` 스펙이 기준이고, 처리방침은 그 결과를 **있는 그대로** 적는다. **탈퇴 문구는 `chzzk.account.deletion-enabled` 플래그를 따른다:** legal-pages는 12/15에 배포되고 탈퇴는 12/16(#70)에 켜지므로, 꺼져 있는 동안 처리방침·지원 페이지에는 "탈퇴 기능 준비 중, 그동안은 `support@zoek.im`으로 요청"을 보이고, 켜지면 `/account` 안내로 바뀐다. 두 상태를 모두 테스트한다.
     - 지움: 아이디·닉네임·비밀번호 해시(덮어씀), 내 방송(영상 파일 포함)·댓글, 내가 보낸 후원 메시지
     - **익명화해 남김:** 회원 행(회원 번호·가입 시각만 남고 누구인지 알 수 없음). 후원 기록과의 연결 때문이다
     - 남김: 후원 기록(주문 번호, 결제 키, 금액, 상태·실패 사유, 시각). 받은·보낸 회원은 "탈퇴한 회원"으로 표시
   - 후원 기록: 결제 기록이라 탈퇴 뒤에도 남긴다. 다만 회원을 알아볼 수 없게 처리한다(`account-deletion`). 전자상거래법의 대금결제 기록 보존 기간(5년)을 근거로 적되, **"5년 이상 보관하며 자동으로 지우지는 않는다"**고 쓴다. 5년 뒤 지우는 작업이 아직 없으므로 "5년 보유"라고 쓰면 사실과 다르다(지우는 작업은 V2 후보).
   - **법률 자문을 받은 문서가 아니다.** 포트폴리오 서비스 기준으로 사실을 정확히 적는 데 집중한다. 페이지에도 시행일을 적는다.
5. **연락처.** 개인정보 보호책임자와 문의처에 이메일이 필요하다. 개인 메일 주소를 공개하지 않도록 **Cloudflare Email Routing으로 `support@zoek.im`을 만들어 개인 메일로 전달**하는 방식을 권한다. 무료이고, 이미 `zoek.im` DNS가 Cloudflare에 있다. 주소는 설정 값 `chzzk.legal.contact-email`(환경변수 `CHZZK_LEGAL_CONTACT_EMAIL`)로 넣고, 템플릿에 직접 쓰지 않는다. **2026-12-11 확정: `support@zoek.im`.**
6. **지원 페이지 내용:** 서비스 한 줄 소개, 문의 이메일, 자주 묻는 것 세 가지(신고 방법 → `ugc-moderation` 화면, 회원 탈퇴 방법 → `account-deletion` 화면, 앱 설치 → `/download`, 앱 안에서는 숨김), 처리방침 링크. 신고·탈퇴 화면이 아직 없으면 그 모듈이 배포될 때 링크를 켠다(링크 주소는 지금 정해 둔다: `/account`, 신고는 각 방송·댓글 화면의 "신고").
7. **바닥글.** `fragments/layout`에 바닥글을 새로 만들고 "개인정보처리방침 · 지원" 링크를 둔다. 앱에서 연 웹 화면에도 보인다. 회원가입 화면에는 가입 버튼 위에 "가입하면 개인정보처리방침에 따라 정보를 처리합니다" 문장과 링크를 둔다. 별도 동의 체크박스는 두지 않는다(계약 이행에 필요한 최소 정보만 받기 때문).
8. **새 의존성·DB 변경 없음.**

## Tech Stack

기존 그대로: Spring Boot 4.1 MVC, Thymeleaf(`fragments/layout`), `app.css`, JUnit 5 + MockMvc.

## Commands

```bash
./gradlew test --tests 'kr.devcourse.chzzk.LegalPagesWebTest'
./gradlew test
./gradlew bootRun                                         # http://localhost:8080/privacy, /support
curl -s https://tadak.zoek.im/privacy | grep -c '싱가포르'    # 배포 후
```

## Project Structure

```
src/main/java/kr/devcourse/chzzk/legal/LegalController.java   → GET /privacy, GET /support
src/main/java/kr/devcourse/chzzk/legal/LegalProperties.java   → 연락 이메일·시행일 설정 바인딩
src/main/resources/templates/legal/privacy.html               → 개인정보처리방침
src/main/resources/templates/legal/support.html               → 지원
src/main/resources/templates/fragments/layout.html            → 바닥글(처리방침·지원 링크)
src/main/resources/templates/member/signup.html               → 처리방침 안내 문장
src/main/resources/static/css/app.css                         → 바닥글·본문 스타일 몇 줄
src/main/resources/application.properties                     → chzzk.legal.*
src/test/java/kr/devcourse/chzzk/LegalPagesWebTest.java       → 새 테스트
README.md, .env.example                                       → 공개 주소 표에 두 페이지, 새 환경변수
```

## Code Style

```java
/** 개인정보처리방침·지원 페이지. 내용은 템플릿에 있고, 연락처·시행일만 설정에서 받는다(개인 메일을 코드에 남기지 않기 위해). */
@Controller
class LegalController {

    private final LegalProperties legal;

    LegalController(LegalProperties legal) {
        this.legal = legal;
    }

    /** 스토어 등록 정보의 "개인정보 처리방침 URL"이 가리키는 주소라 경로를 바꾸지 않는다. */
    @GetMapping("/privacy")
    String privacy(Model model) {
        model.addAttribute("legal", legal);
        return "legal/privacy";
    }
}
```

- 도메인 단위 패키지(`legal`), 패키지 전용 접근(기존 컨트롤러와 같음).
- 화면 문구는 한국어, 처리방침은 짧은 문장과 표로 쓴다.

## Testing Strategy

- **MockMvc(`LegalPagesWebTest`):** `/privacy`·`/support`가 비로그인으로 200. 처리방침에 수집 항목(아이디·닉네임·비밀번호는 암호화해 저장), 국외 이전(싱가포르·Oracle), 위탁(토스페이먼츠), 보유 기간(탈퇴 시 삭제, 후원 기록 "5년 이상 보관"), 설정한 연락 이메일, 시행일이 있다. 지원 페이지에 연락 이메일과 처리방침 링크가 있다. 아무 화면(예: `/`)의 바닥글에 두 링크가 있다. 회원가입 화면에 처리방침 링크가 있다.
- **설정:** 연락 이메일을 바꾸면 페이지에 그 값이 나온다(테스트 프로퍼티로 확인).
- **수동:** 휴대폰 너비에서 표가 넘치지 않는다. 배포 후 공개 주소에서 두 페이지 확인.

## Boundaries

- **Always:** 테스트 먼저, 코드가 실제로 저장하는 것만 적기(가정 2 표와 대조), 연락처는 설정 값으로.
- **Ask first:** 저장 항목이 표와 다르다는 것을 발견했을 때(방침을 고칠지 코드를 고칠지), 동의 체크박스 추가, 새 의존성.
- **Never:** 개인 메일 주소를 저장소에 커밋, 실제로 하지 않는 보호 조치를 적기, 법률 자문을 받은 것처럼 쓰기.

## Success Criteria

1. `https://tadak.zoek.im/privacy`와 `/support`가 비로그인으로 열린다.
2. 처리방침에 가정 2~4의 항목(수집 항목, 목적, 보유 기간, 위탁, 국외 이전, 이용자 권리, 보호책임자 연락처, 시행일)이 모두 있다.
3. 모든 화면 바닥글과 회원가입 화면에서 처리방침으로 갈 수 있다.
4. 연락 이메일이 설정 값에서 나오고, 저장소에 개인 메일 주소가 없다.
5. 휴대폰 너비에서 가로 스크롤이 없다.
6. `./gradlew test` 통과.
7. README 공개 주소 표에 두 페이지가 있다.

## Out of Scope (Deferred)

- 이용약관 → `ugc-moderation`에서 만든다(UGC 심사 실무상 무관용 약관 동의가 필요해 당김)
- 영어 페이지 → 1.0은 한국 스토어만
- 쿠키 동의 배너 → 필수 쿠키(로그인·CSRF)만 쓴다
- 신고·탈퇴 화면 자체 → `ugc-moderation`, `account-deletion`

## Risks

| 위험 | 영향 | 대응 |
|---|---|---|
| 처리방침 내용이 실제 코드와 어긋남(나중에 기능이 바뀜) | 중 | 표의 각 줄에 근거 코드를 적어 둠. 저장 항목을 바꾸는 PR은 처리방침도 고친다(Boundaries) |
| 연락 이메일 준비가 늦어짐 | 중 | Cloudflare Email Routing은 설정 몇 분. 안 되면 임시로 GitHub Issues 주소를 지원 경로로 쓰고 이메일은 나중에 |
| `ugc-moderation`·`account-deletion`이 늦어 지원 페이지 링크가 빔 | 낮 | 링크 주소를 미리 정해 두고, 그 모듈 배포 때 켠다 |

## Open Questions

1. ~~공개할 연락 이메일~~ → 2026-12-11 확정: `support@zoek.im`(Cloudflare Email Routing으로 개인 메일에 전달, 사용자가 설정). 받기 전용이라 답장은 개인 메일에서 나간다.
2. **시행일:** 배포일(12/15 목표)로 한다.
