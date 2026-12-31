package kr.devcourse.chzzk.member;

import java.util.Collection;
import org.springframework.security.authentication.RememberMeAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;

/**
 * 로그인 유지 토큰으로 되살린 인증. 어느 토큰에서 왔는지(해시)를 함께 들고 세션에 저장된다(ADR 0006).
 *
 * <p>출처를 세션 속성이 아니라 인증 안에 두는 이유: 같은 세션에서 비밀번호로 다시 로그인하면 인증이 통째로 바뀌므로
 * 출처도 저절로 사라진다. 그 뒤에는 토큰이 지워져도 본인의 세션이 끊기지 않는다.
 */
class RememberedAuthentication extends RememberMeAuthenticationToken {

    private final String tokenHash;

    RememberedAuthentication(String key, MemberPrincipal principal, Collection<? extends GrantedAuthority> authorities,
                             String tokenHash) {
        super(key, principal, authorities);
        this.tokenHash = tokenHash;
    }

    /** 출처 토큰의 해시. 원문은 세션 저장소(Redis)에도 남기지 않는다. */
    String tokenHash() {
        return tokenHash;
    }

    /** 다른 토큰에서 온 인증은 같은 회원이어도 다르다. */
    @Override
    public boolean equals(Object other) {
        return super.equals(other) && other instanceof RememberedAuthentication that && tokenHash.equals(that.tokenHash);
    }

    @Override
    public int hashCode() {
        return 31 * super.hashCode() + tokenHash.hashCode();
    }
}
