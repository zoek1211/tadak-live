package kr.devcourse.chzzk.member;

import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

/** Spring Security의 사용자 조회 연동: 아이디로 회원을 찾는다. 탈퇴한 회원은 찾지 않는다(ADR 0005). */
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
                .map(MemberPrincipal::new)
                .orElseThrow(() -> new UsernameNotFoundException("no such member"));
    }
}
