package kr.devcourse.chzzk.member;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * 회원: 아이디(유일)·비밀번호 해시·닉네임·가입 시각. 평문 비밀번호는 저장하지 않는다.
 * 운영자가 이용을 정지하면 정지 시각을 기록한다(로그인 불가).
 * 탈퇴하면 행을 지우지 않고 알아볼 수 없게 바꾼다(익명화, ADR 0005): 후원 기록의 두 외래 키(donor·recipient)가 필수라 행을 지울 수 없다.
 */
@Entity
@Table(name = "member")
public class Member {

    /** 탈퇴한 회원이 화면(후원 내역 등)에 보이는 이름. */
    public static final String DELETED_NICKNAME = "탈퇴한 회원";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 20)
    private String loginId;

    @Column(nullable = false, length = 100)
    private String passwordHash;

    @Column(nullable = false, length = 20)
    private String nickname;

    @Column(nullable = false)
    private Instant joinedAt;

    /** 탈퇴한 시각. 비어 있으면 정상 회원이다. 비어도 되는 열이라 ddl-auto=update 가 기존 행에 영향 없이 더한다. */
    private Instant deletedAt;

    /**
     * 운영자가 이용을 정지한 시각(SPEC-ugc-moderation.md 가정 7). 비어 있으면 정지되지 않은 회원이다.
     * deletedAt 처럼 비어도 되는 열이라 ddl-auto=update 가 기존 행에 영향 없이 더한다.
     */
    private Instant suspendedAt;

    protected Member() {
    }

    Member(String loginId, String passwordHash, String nickname) {
        this.loginId = loginId;
        this.passwordHash = passwordHash;
        this.nickname = nickname;
        this.joinedAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public String getLoginId() {
        return loginId;
    }

    public String getNickname() {
        return nickname;
    }

    public Instant getJoinedAt() {
        return joinedAt;
    }

    /** 탈퇴한 시각. 정상 회원이면 null. */
    public Instant getDeletedAt() {
        return deletedAt;
    }

    /** 탈퇴했는지. */
    public boolean isDeleted() {
        return deletedAt != null;
    }

    /** 이용이 정지된 시각. 정지되지 않았으면 null. */
    public Instant getSuspendedAt() {
        return suspendedAt;
    }

    /** 이용이 정지됐는지. 정지된 회원은 로그인할 수 없고 남은 세션도 끊긴다. */
    public boolean isSuspended() {
        return suspendedAt != null;
    }

    /**
     * 이용을 정지한다. 이미 정지된 회원이면 처음 정지한 시각을 그대로 둔다(언제부터 정지였는지가 기록이다).
     * 해제하는 메서드는 없다: 드문 일이라 운영자가 DB 에서 한다(스펙 Out of scope).
     */
    void suspend() {
        if (suspendedAt == null) {
            suspendedAt = Instant.now();
        }
    }

    String getPasswordHash() {
        return passwordHash;
    }

    /**
     * 알아볼 수 없게 바꾼다(탈퇴). 원래 아이디·닉네임·비밀번호 해시를 덮어써 남기지 않는다.
     * 원래 아이디는 비워 주므로 같은 아이디로 새로 가입할 수 있다.
     *
     * @param anonymousLoginId   겹치지 않는 무작위 아이디(deleted-…). 회원 번호를 쓰지 않는다: 화면·로그에 DB 번호가 드러나지 않게
     * @param unusablePasswordHash 버린 무작위 값의 해시. 어떤 비밀번호와도 맞지 않는다
     */
    void anonymize(String anonymousLoginId, String unusablePasswordHash) {
        this.loginId = anonymousLoginId;
        this.passwordHash = unusablePasswordHash;
        this.nickname = DELETED_NICKNAME;
        this.deletedAt = Instant.now();
        // 탈퇴한 회원에게는 정지 기록도 남기지 않는다: 누구였는지 알 수 없게 된 행에 처분 이력만 남을 이유가 없다
        this.suspendedAt = null;
    }
}
