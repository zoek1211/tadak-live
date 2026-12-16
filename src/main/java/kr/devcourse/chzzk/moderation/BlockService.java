package kr.devcourse.chzzk.moderation;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 차단: 회원이 다른 회원을 차단한다(SPEC-ugc-moderation.md 가정 3). 차단은 보는 사람 기준이라 화면을 그릴 때 거르고, 데이터는 지우지 않는다.
 * 댓글·방송 목록 모듈이 "이 사람이 차단한 회원 번호"를 물어 스스로 거른다.
 *
 * <p>이 클래스는 회원을 번호로만 다룬다. "이 댓글의 작성자가 누구인가"나 "지금 로그인한 회원이 누구인가"는 위 층(report 의 차단 화면)이
 * 알아내 번호로 넘긴다.
 */
@Service
public class BlockService {

    /**
     * 내가 한 차단 한 건. 해제는 회원 번호가 아니라 이 행의 번호({@code id})로 한다: 회원 번호를 화면에 내보내지 않기 위해서다.
     *
     * @param blockedId 차단당한 회원. 서버 안에서 닉네임을 찾는 데만 쓰고 화면에 내지 않는다
     */
    public record Block(Long id, Long blockedId, Instant blockedAt) {
    }

    private final MemberBlockRepository blocks;

    BlockService(MemberBlockRepository blocks) {
        this.blocks = blocks;
    }

    /** 보는 사람(viewerId)이 차단한 회원 번호들. 비로그인이면 빈 집합(거르지 않음). */
    @Transactional(readOnly = true)
    public Set<Long> blockedBy(Long viewerId) {
        if (viewerId == null) {
            return Set.of();
        }
        return blocks.findBlockedIds(viewerId);
    }

    /** blockerId 가 blockedId 를 차단했는가. 어느 쪽이든 없으면(소유자 없는 방송, 비로그인) false. */
    @Transactional(readOnly = true)
    public boolean isBlocked(Long blockerId, Long blockedId) {
        return blockerId != null && blockedId != null && blocks.existsByBlockerIdAndBlockedId(blockerId, blockedId);
    }

    /**
     * 차단한다. 이미 차단한 회원이면 아무 일도 없다(같은 버튼을 두 번 눌러도 오류가 아니다).
     *
     * <p>일부러 {@code @Transactional}을 붙이지 않았다. 거의 동시에 온 두 요청은 둘 다 "아직 없음"을 보고 저장하려다 하나가 유일 제약에 걸린다.
     * 그 예외를 여기서 잡아 "이미 차단됨"으로 넘기려면, 저장이 자기 트랜잭션에서 끝나 있어야 한다: 바깥 트랜잭션 안에서 제약 위반이 나면
     * 그 트랜잭션은 되돌리기로 표시되어, 예외를 잡아도 커밋 때 실패한다.
     *
     * @throws InvalidBlockException 자기 자신을 차단하려 함
     */
    public void block(Long blockerId, Long blockedId) {
        if (blockerId.equals(blockedId)) {
            throw new InvalidBlockException("나 자신은 차단할 수 없습니다.");
        }
        if (blocks.existsByBlockerIdAndBlockedId(blockerId, blockedId)) {
            return;
        }
        try {
            blocks.saveAndFlush(new MemberBlock(blockerId, blockedId));
        } catch (DataIntegrityViolationException e) {
            // 이 테이블에서 위반할 수 있는 제약은 (차단한, 차단된) 유일 제약뿐이다(나머지 열은 위에서 채운 값이다): 동시에 온 같은 차단이다
        }
    }

    /** 내가 차단한 회원들(최근에 차단한 순). 내 정보 화면의 "차단한 회원" 목록이 쓴다. */
    @Transactional(readOnly = true)
    public List<Block> blocksOf(Long blockerId) {
        return blocks.findByBlockerIdOrderByCreatedAtDescIdDesc(blockerId).stream()
                .map(block -> new Block(block.getId(), block.getBlockedId(), block.getCreatedAt())).toList();
    }

    /**
     * 차단을 해제한다. 그 행의 차단한 회원이 blockerId 일 때만 지운다: 행 번호는 차례로 늘어나 추측할 수 있으므로,
     * 번호만 믿고 지우면 남의 차단을 풀 수 있다(CODING_STANDARDS "권한").
     *
     * @return 지웠으면 true. 없는 행이거나 남의 행이면 false(부르는 쪽이 404 로 답한다)
     */
    @Transactional
    public boolean unblock(Long blockId, Long blockerId) {
        return blocks.deleteOwned(blockId, blockerId) > 0;
    }

    /**
     * 이 회원이 낀 차단(차단한 것과 차단당한 것)을 모두 지운다. 회원이 탈퇴할 때 위 층의 탈퇴 리스너가 탈퇴 트랜잭션 안에서 부른다.
     * 이 패키지는 회원 모듈의 탈퇴 이벤트 타입을 알 수 없어(순환) 직접 듣지 않는다.
     */
    @Transactional
    public void deleteAllInvolving(Long memberId) {
        blocks.deleteInvolving(memberId);
    }
}
