package kr.devcourse.chzzk.member;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * 기기(브라우저·앱) 하나에서 유지하는 로그인 한 건(ADR 0006). 쿠키에 든 토큰의 해시와 회원, 만료 시각을 둔다.
 * 행을 지우면 그 쿠키는 복사본까지 바로 쓸 수 없게 된다.
 *
 * <p>회원은 아이디가 아니라 번호로 든다: 탈퇴하면 아이디가 바뀌고, 같은 아이디로 다른 사람이 새로 가입할 수 있다.
 */
@Entity
@Table(name = "remembered_login",
        // 탈퇴·정지는 회원으로, 정리는 만료 시각으로 찾아 지운다
        indexes = {@Index(name = "ix_remembered_login_member", columnList = "member_id"),
                @Index(name = "ix_remembered_login_expires", columnList = "expires_at")})
class RememberedLogin {

    /** 토큰의 SHA-256(16진수 64자). 원문을 두지 않아, DB 가 새어 나가도 그 값으로 로그인할 수 없다. */
    @Id
    @Column(name = "token_hash", length = 64)
    private String tokenHash;

    @Column(name = "member_id", nullable = false)
    private Long memberId;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    protected RememberedLogin() {
    }

    RememberedLogin(String tokenHash, Long memberId, Instant expiresAt) {
        this.tokenHash = tokenHash;
        this.memberId = memberId;
        this.expiresAt = expiresAt;
    }

    Long getMemberId() {
        return memberId;
    }

    /** 이 시각에 이미 만료됐는지. 쿠키의 만료일은 브라우저가 지키는 것이라 서버도 따로 확인한다. */
    boolean isExpiredAt(Instant now) {
        return !expiresAt.isAfter(now);
    }
}
