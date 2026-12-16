package kr.devcourse.chzzk.member;

import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

/** Spring Security의 사용자 조회 연동: 아이디로 회원을 찾는다. 탈퇴한 회원(ADR 0005)과 이용이 정지된 회원은 찾지 않는다. */
@Service
class MemberDetailsService implements UserDetailsService {

    private final MemberRepository members;

    MemberDetailsService(MemberRepository members) {
        this.members = members;
    }

    @Override
    public UserDetails loadUserByUsername(String loginId) throws UsernameNotFoundException {
        return members.findByLoginId(loginId)
                // 탈퇴한 회원은 없는 회원으로 다룬다. 익명화한 해시는 어떤 비밀번호와도 맞지 않지만, 비교 전에 걸러 두 겹으로 막는다
                .filter(member -> !member.isDeleted())
                // 정지된 회원도 로그인할 수 없다. "정지됨"이라고 따로 알리지 않고 같은 실패로 답한다:
                // 이 조회는 비밀번호를 확인하기 전이라, 다르게 답하면 아이디만 아는 남이 그 계정의 정지 여부를 알 수 있다
                .filter(member -> !member.isSuspended())
                .map(MemberPrincipal::new)
                .orElseThrow(() -> new UsernameNotFoundException("no such member"));
    }
}
