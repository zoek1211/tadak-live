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
    }
}
