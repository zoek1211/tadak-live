package kr.devcourse.chzzk.moderation;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;

/**
 * 회원 차단 한 건: 누가(blocker) 누구를(blocked) 언제 차단했는가(SPEC-ugc-moderation.md 가정 3).
 *
 * <p>회원을 {@code Member} 연관이 아니라 번호({@code Long})로만 든다. 이 패키지(moderation)는 아래 층이라 어떤 도메인도 import 하지 않는다:
 * 회원 모듈이 이미 이 패키지(금지어)를 쓰므로, 여기서 회원 모듈을 알면 순환 의존이 된다. 그래서 외래 키도 없고,
 * 회원이 탈퇴할 때의 정리는 위 층(report 의 탈퇴 리스너)이 {@link BlockService#deleteAllInvolving}으로 한다.
 */
@Entity
@Table(name = "member_block",
        // 같은 사람을 두 번 차단한 행이 생기지 않게 DB 가 막는다(동시에 두 번 눌러도 한 행)
        uniqueConstraints = @UniqueConstraint(name = "uk_member_block_pair", columnNames = {"blocker_id", "blocked_id"}),
        // "이 회원이 낀 차단 모두 지우기"(탈퇴)가 blocked_id 로도 찾는다. blocker_id 는 위 유일 제약의 색인이 맡는다
        indexes = @Index(name = "ix_member_block_blocked", columnList = "blocked_id"))
class MemberBlock {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "blocker_id", nullable = false)
    private Long blockerId;

    @Column(name = "blocked_id", nullable = false)
    private Long blockedId;

    @Column(nullable = false)
    private Instant createdAt;

    protected MemberBlock() {
    }

    MemberBlock(Long blockerId, Long blockedId) {
        this.blockerId = blockerId;
        this.blockedId = blockedId;
        this.createdAt = Instant.now();
    }

    Long getId() {
        return id;
    }

    Long getBlockedId() {
        return blockedId;
    }

    Instant getCreatedAt() {
        return createdAt;
    }
}
