package kr.devcourse.chzzk.member;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 로그인 유지 토큰의 발급·확인·폐기(ADR 0006). 쿠키는 {@link MemberRememberMeServices}가 다룬다.
 *
 * <p>토큰은 로그인할 때 한 번 만들고 30일 동안 바꾸지 않는다. 확인은 읽기만 하므로 같은 쿠키의 요청이 몇 개가 겹쳐도,
 * 응답을 잃어버려도 결과가 같다.
 */
@Service
class RememberedLoginService {

    /** 로그인한 때부터 센다. 써도 늘어나지 않고 되살린 세션도 토큰과 함께 끝나므로, 훔친 쿠키도 이 기간을 넘기지 못한다. */
    static final Duration VALIDITY = Duration.ofDays(30);
    /** 새 로그인이 대신한 토큰의 표시를 남겨 두는 시간. 로그인과 겹쳐 온 요청이 끝날 때까지면 되므로 넉넉하다. */
    private static final Duration REPLACED_KEPT = Duration.ofHours(1);
    /** 256비트 무작위 값. 추측할 수 없으므로 비밀번호와 달리 느린 해시(BCrypt)가 필요 없다. */
    private static final int TOKEN_BYTES = 32;

    private final RememberedLoginRepository logins;
    private final MemberRepository members;
    private final SecureRandom random = new SecureRandom();

    RememberedLoginService(RememberedLoginRepository logins, MemberRepository members) {
        this.logins = logins;
        this.members = members;
    }

    /** 이 회원의 새 토큰을 만들어 해시만 저장하고, 쿠키에 넣을 원문을 돌려준다. */
    @Transactional
    String issue(Long memberId) {
        Instant now = Instant.now();
        // 따로 도는 정리 작업 없이, 행이 늘어나는 때에 만료된 행을 함께 치운다
        logins.deleteExpired(now, now.minus(REPLACED_KEPT));
        byte[] bytes = new byte[TOKEN_BYTES];
        random.nextBytes(bytes);
        // 쿠키에 그대로 넣을 수 있는 글자만 쓰는 인코딩
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        logins.save(new RememberedLogin(hash(token), memberId, now.plus(VALIDITY)));
        return token;
    }

    /**
     * 이 토큰으로 로그인할 회원. 모르는 토큰, 만료된 토큰, 탈퇴했거나 정지된 회원이면 비어 있다.
     * 탈퇴·정지 때 토큰을 지우지만, 그와 겹친 로그인이 늦게 저장한 토큰이 남을 수 있어 여기서도 회원을 확인하고 지운다.
     */
    @Transactional
    Optional<MemberPrincipal> restore(String token) {
        Optional<RememberedLogin> login = logins.findById(hash(token))
                .filter(found -> !found.isExpiredAt(Instant.now()));
        if (login.isEmpty()) {
            return Optional.empty();
        }
        Long memberId = login.get().getMemberId();
        Optional<Member> member = members.findById(memberId)
                .filter(found -> !found.isDeleted() && !found.isSuspended());
        if (member.isEmpty()) {
            logins.deleteByMemberId(memberId);
        }
        return member.map(MemberPrincipal::new);
    }

    /** 이 해시의 토큰이 아직 쓸 수 있는지: 지워지지 않았고 만료되지 않았다. 되살린 세션을 계속 믿어도 되는지 묻는 데 쓴다. */
    boolean isActive(String tokenHash) {
        return logins.existsByTokenHashAndExpiresAtAfter(tokenHash, Instant.now());
    }

    /** 이 토큰 하나를 못 쓰게 한다(그 기기의 로그아웃). 모르는 토큰이면 아무 일도 하지 않는다. */
    @Transactional
    void forget(String token) {
        logins.deleteByTokenHash(hash(token));
    }

    /**
     * 같은 브라우저에서 새로 로그인해 이 토큰을 못 쓰게 한다. {@link #forget}과 달리 {@link #isReplaced}가 알아볼 표시를 잠시 남긴다.
     * 모르는 토큰이면 아무 일도 하지 않는다.
     */
    @Transactional
    void replace(String token) {
        logins.replaceByTokenHash(hash(token), Instant.now());
    }

    /** 이 해시의 토큰이 로그아웃이나 만료로 끝난 것이 아니라 새 로그인으로 바뀌었는지(#189). */
    boolean isReplaced(String tokenHash) {
        return logins.existsByTokenHashAndReplacedAtIsNotNull(tokenHash);
    }

    /** 이 회원의 토큰을 모두 못 쓰게 한다(탈퇴, 이용 정지). 부르는 쪽의 트랜잭션에 함께 묶인다. */
    @Transactional
    void forgetAll(Long memberId) {
        logins.deleteByMemberId(memberId);
    }

    /** 토큰 원문의 SHA-256(16진수). DB 와 세션에는 이 값만 둔다. */
    static String hash(String token) {
        try {
            MessageDigest sha256 = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(sha256.digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 은 모든 자바 실행 환경에 있어야 합니다", e);
        }
    }
}
