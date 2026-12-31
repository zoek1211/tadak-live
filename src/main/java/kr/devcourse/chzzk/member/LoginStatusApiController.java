package kr.devcourse.chzzk.member;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 앱(데스크톱·모바일) 첫 화면이 머리글에 "로그인"을 보일지 정하려고 묻는 로그인 여부(#170). 계약: SPEC-broadcast-api.md
 *
 * <p>앱 첫 화면은 서버와 다른 출처라 쿠키를 실을 수 없어, 앱의 Rust 쪽이 웹뷰 쿠키를 실어 묻는다. 브라우저의 다른 출처 요청은
 * /api/** CORS 가 쿠키를 허용하지 않으므로 응답을 읽어도 언제나 비로그인으로 보인다.
 * 화면 표시용이다: 이 답으로 권한을 판단하지 않는다(권한은 요청마다 서버가 다시 검사한다).
 */
@RestController
class LoginStatusApiController {

    /** 로그인 여부 하나만 담는다. 닉네임·회원 번호 등은 넣지 않는다: 앱이 필요로 하지 않는 정보는 내보내지 않는다. */
    record LoginStatus(boolean loggedIn) {
    }

    /**
     * 요청의 세션이 로그인된 회원의 것인지 답한다.
     *
     * <p>탈퇴·이용 정지된 회원의 남은 세션으로 처음 물으면 여기까지 오지 않는다: DeletedMemberFilter 가 세션을 끊고 401 로 답한다
     * (Accept: application/json 요청 기준). 세션이 없어진 다음 요청부터 200 과 거짓이다. 부르는 쪽은 401 도 비로그인으로 봐야 한다.
     */
    @GetMapping("/api/login-status")
    ResponseEntity<LoginStatus> loginStatus(@AuthenticationPrincipal MemberPrincipal principal) {
        // 요청한 사람마다 답이 다르고 로그아웃하면 바로 바뀐다. 보안 기본 헤더에 기대지 않고 저장 금지를 여기서 밝힌다
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(new LoginStatus(principal != null));
    }
}
