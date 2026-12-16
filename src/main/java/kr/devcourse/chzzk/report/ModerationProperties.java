package kr.devcourse.chzzk.report;

import java.util.HashMap;
import java.util.Map;
import kr.devcourse.chzzk.member.MemberPrincipal;
import kr.devcourse.chzzk.member.MemberService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 운영자가 누구인지 아는 유일한 곳(SPEC-ugc-moderation.md 가정 6). 역할 테이블 없이 설정 {@code chzzk.moderation.admins}
 * (환경변수 {@code CHZZK_ADMINS})에 {@code 회원 번호:로그인 아이디} 쌍을 쉼표로 적는다(예: {@code 12:admin01}).
 *
 * <p>번호와 아이디가 <b>둘 다</b> 맞아야 운영자다.
 * <ul>
 *   <li>아이디만 보면: 탈퇴하면 아이디가 풀리므로 누군가 그 아이디로 새로 가입해 운영자가 될 수 있다.</li>
 *   <li>번호만 보면: DB 를 새로 만들면 번호가 1부터 다시 매겨져 낯선 가입자가 운영자가 된다.</li>
 * </ul>
 * 형식이 틀리거나 아이디가 가입 규칙(MemberService)에 맞지 않으면 앱 기동을 실패시킨다: 조용히 "운영자 없음"이 되면 신고를 처리할 사람이 없다는 것을 아무도 모른다.
 * 빈 값은 허용한다(운영자 없음, 개발 기본값).
 */
@Component
public class ModerationProperties {

    /** 회원 번호 → 그 번호여야 하는 로그인 아이디. */
    private final Map<Long, String> admins;

    ModerationProperties(@Value("${chzzk.moderation.admins:}") String admins) {
        this.admins = parse(admins);
    }

    /** 이 로그인 정보가 운영자인가. 로그인 정보에 번호와 아이디가 모두 있어 DB 를 조회하지 않는다. 비로그인(null)이면 false. */
    public boolean isAdmin(MemberPrincipal member) {
        return member != null && isAdmin(member.memberId(), member.getUsername());
    }

    /**
     * 운영자가 아니면 {@link AdminOnlyException}(403, AdminAdvice 가 처리). 운영자 전용 요청을 받는 컨트롤러 메서드가 맨 먼저 부른다:
     * 화면에서 버튼을 숨기는 것만으로는 주소를 직접 부르는 요청을 막지 못한다.
     */
    void requireAdmin(MemberPrincipal member) {
        if (!isAdmin(member)) {
            throw new AdminOnlyException();
        }
    }

    /** 번호와 아이디가 둘 다 설정의 한 쌍과 맞는가. */
    boolean isAdmin(Long memberId, String loginId) {
        return memberId != null && loginId != null && loginId.equals(admins.get(memberId));
    }

    private static Map<Long, String> parse(String value) {
        Map<Long, String> pairs = new HashMap<>();
        if (value == null || value.isBlank()) {
            return pairs;
        }
        // limit -1: 끝의 빈 칸도 버리지 않는다("12:admin01," 는 쉼표 뒤가 비었으니 틀린 형식이다)
        for (String raw : value.split(",", -1)) {
            String pair = raw.strip();
            int colon = pair.indexOf(':');
            String loginId = colon < 0 ? "" : pair.substring(colon + 1).strip();
            Long memberId = colon < 0 ? null : positiveNumber(pair.substring(0, colon).strip());
            // 아이디는 가입 규칙으로 본다: "12:Admin01" 같은 오타는 어떤 회원과도 맞지 않아, 통과시키면 조용히 운영자가 없어진다
            if (memberId == null || !MemberService.isValidLoginId(loginId)) {
                // 값 전체는 메시지에 넣지 않는다: 설정에만 두기로 한 값이 실행 기록에 남지 않게
                throw new IllegalStateException("chzzk.moderation.admins(CHZZK_ADMINS) 형식이 틀렸습니다. "
                        + "'회원 번호:로그인 아이디' 쌍을 쉼표로 적어 주세요(예: 12:admin01). 아이디는 영문 소문자·숫자 4~20자입니다.");
            }
            if (pairs.put(memberId, loginId) != null) {
                throw new IllegalStateException("chzzk.moderation.admins(CHZZK_ADMINS)에 같은 회원 번호가 두 번 있습니다.");
            }
        }
        return pairs;
    }

    private static Long positiveNumber(String text) {
        try {
            long number = Long.parseLong(text);
            return number > 0 ? number : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
