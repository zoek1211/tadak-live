package kr.devcourse.chzzk.comment;

import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import kr.devcourse.chzzk.broadcast.RecordedBroadcastDeleted;
import kr.devcourse.chzzk.broadcast.RecordedBroadcastRepository;
import kr.devcourse.chzzk.live.LiveBroadcastRepository;
import kr.devcourse.chzzk.live.LiveDeleted;
import kr.devcourse.chzzk.member.Member;
import kr.devcourse.chzzk.member.MemberDeleting;
import kr.devcourse.chzzk.moderation.BannedWords;
import kr.devcourse.chzzk.moderation.BlockService;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 댓글 모듈의 공개 인터페이스: 목록·작성·수정·삭제(수정·삭제는 작성자만).
 * 화면은 Thymeleaf에서 {@code @commentService.list(...)}로 목록을 읽는다.
 */
@Service
public class CommentService {

    /**
     * 화면과 JSON이 함께 쓰는 댓글 한 건. {@code updatedAt}은 수정된 적이 없으면 null,
     * {@code mine}은 목록을 읽는 회원이 작성자인지(회원 id는 밖으로 내지 않는다).
     */
    public record CommentView(Long id, String authorNickname, String body, Instant createdAt, Instant updatedAt,
                              boolean mine) {
    }

    /** 수정·삭제가 끝난 댓글이 달린 방송(화면으로 돌아가는 데 쓴다). */
    public record Target(BroadcastKind kind, Long broadcastId) {
    }

    /**
     * 다른 모듈(신고)이 댓글 하나를 물을 때 받는 요약. 작성자 번호는 서버 안에서 "누구의 댓글인가"를 판단하는 데만 쓰고
     * 화면이나 JSON 으로 내보내지 않는다.
     */
    public record CommentSummary(Long id, Long authorId, String authorNickname, String body, BroadcastKind kind,
                                 Long broadcastId) {
    }

    private final CommentRepository comments;
    private final RecordedBroadcastRepository recorded;
    private final LiveBroadcastRepository live;
    private final EntityManager entityManager;
    private final BannedWords bannedWords;
    private final BlockService blocks;

    CommentService(CommentRepository comments, RecordedBroadcastRepository recorded,
                   LiveBroadcastRepository live, EntityManager entityManager, BannedWords bannedWords,
                   BlockService blocks) {
        this.blocks = blocks;
        this.comments = comments;
        this.recorded = recorded;
        this.live = live;
        this.entityManager = entityManager;
        this.bannedWords = bannedWords;
    }

    /**
     * 방송의 댓글을 오래된 순으로 돌려준다. 누구나 읽을 수 있고, {@code viewerId}(비로그인이면 null)의 댓글은 mine이 된다.
     * 보는 사람이 차단한 회원의 댓글은 뺀다(SPEC-ugc-moderation.md 가정 3). 차단은 보는 사람 기준이라 댓글을 지우지 않고 여기서 거른다:
     * 화면(HTML)과 JSON 이 모두 이 메서드를 거치므로 한 곳에서 거르면 둘 다 걸러진다.
     */
    @Transactional(readOnly = true)
    public List<CommentView> list(BroadcastKind kind, Long broadcastId, Long viewerId) {
        Set<Long> hiddenAuthors = blocks.blockedBy(viewerId);
        return comments.findOldestFirst(kind, broadcastId).stream()
                .filter(c -> !hiddenAuthors.contains(c.getAuthor().getId()))
                .map(c -> view(c, viewerId))
                .toList();
    }

    /** {@link #list}와 같지만 없는 방송이면 {@link BroadcastNotFoundException}. */
    @Transactional(readOnly = true)
    public List<CommentView> listExisting(BroadcastKind kind, Long broadcastId, Long viewerId) {
        requireBroadcast(kind, broadcastId);
        return list(kind, broadcastId, viewerId);
    }

    /** 댓글 하나의 요약. 없는 댓글이면 비어 있다. */
    @Transactional(readOnly = true)
    public Optional<CommentSummary> find(Long commentId) {
        return comments.findById(commentId).map(c -> new CommentSummary(c.getId(), c.getAuthor().getId(),
                c.getAuthor().getNickname(), c.getBody(), c.getKind(), c.getBroadcastId()));
    }

    /**
     * 회원이 방송에 댓글을 단다. 없는 방송이면 {@link BroadcastNotFoundException}, 본문 규칙 위반(금지어 포함)이면 {@link InvalidCommentException}.
     * 방송 소유자가 이 회원을 차단했다면 쓸 수 없다({@link InvalidCommentException}, SPEC-ugc-moderation.md 가정 3). 수정도 같다.
     */
    @Transactional
    public CommentView add(BroadcastKind kind, Long broadcastId, Long memberId, String body) {
        requireNotBlockedByOwner(kind, broadcastId, memberId);
        String validBody = validBody(body);
        Member author = entityManager.getReference(Member.class, memberId);
        Comment saved = comments.save(new Comment(kind, broadcastId, author, validBody));
        return view(saved, memberId);
    }

    /**
     * 작성자만 댓글을 고칠 수 있다.
     *
     * @throws CommentNotFoundException 없는 댓글
     * @throws NotCommentAuthorException 작성자가 아님
     * @throws InvalidCommentException 본문 규칙 위반(금지어 포함), 또는 방송 소유자가 이 회원을 차단함
     */
    @Transactional
    public Target edit(Long commentId, Long memberId, String body) {
        Comment comment = authoredComment(commentId, memberId);
        // 수정도 "쓰기"다: 차단 전에 남긴 댓글을 고쳐 새 내용을 올리면 새 댓글을 쓴 것과 결과가 같다(다른 시청자에게 보인다).
        // 삭제는 막지 않는다: 자기 글을 거두는 일이다
        requireNotBlockedByOwner(comment.getKind(), comment.getBroadcastId(), memberId);
        comment.edit(validBody(body));
        return new Target(comment.getKind(), comment.getBroadcastId());
    }

    /**
     * 작성자만 댓글을 지울 수 있다.
     *
     * @throws CommentNotFoundException 없는 댓글
     * @throws NotCommentAuthorException 작성자가 아님
     */
    @Transactional
    public Target delete(Long commentId, Long memberId) {
        Comment comment = authoredComment(commentId, memberId);
        comments.delete(comment);
        return new Target(comment.getKind(), comment.getBroadcastId());
    }

    /**
     * 운영자가 신고된 댓글을 지운다(SPEC-ugc-moderation.md 가정 7). 작성자가 아니어도 지운다: 부르는 쪽(신고 모듈)이 운영자인지 먼저 확인한다.
     *
     * @return 지웠으면 true, 이미 없는 댓글이면 false(작성자가 먼저 지운 경우로, 오류가 아니다)
     */
    @Transactional
    public boolean deleteByAdmin(Long commentId) {
        Optional<Comment> comment = comments.findById(commentId);
        comment.ifPresent(comments::delete);
        return comment.isPresent();
    }

    private Comment authoredComment(Long commentId, Long memberId) {
        Comment comment = comments.findById(commentId).orElseThrow(CommentNotFoundException::new);
        if (!comment.getAuthor().getId().equals(memberId)) {
            throw new NotCommentAuthorException();
        }
        return comment;
    }

    /** 방송이 삭제되면 그 방송의 댓글도 함께 지운다(방송 삭제와 같은 트랜잭션). */
    @EventListener
    void onRecordedDeleted(RecordedBroadcastDeleted event) {
        comments.deleteByBroadcast(BroadcastKind.RECORDED, event.broadcastId());
    }

    @EventListener
    void onLiveDeleted(LiveDeleted event) {
        comments.deleteByBroadcast(BroadcastKind.LIVE, event.liveId());
    }

    /**
     * 회원이 탈퇴하면 그 회원이 쓴 댓글을 어느 방송에 썼든 모두 지운다(SPEC-account-deletion.md 가정 2).
     * 반드시 탈퇴 트랜잭션 안에서 돌아야 한다(MANDATORY): 새 트랜잭션을 열면 다른 정리가 실패해도 이 삭제는 되돌려지지 않는다.
     * 트랜잭션 없이 이벤트가 오면 바로 예외가 나 그 실수를 드러낸다.
     */
    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    void onMemberDeleting(MemberDeleting event) {
        comments.deleteByAuthor(event.memberId());
    }

    /** 방송이 없으면 {@link BroadcastNotFoundException}. 댓글을 읽거나 달기 전에 공통으로 거친다. */
    private void requireBroadcast(BroadcastKind kind, Long id) {
        boolean exists = switch (kind) {
            case RECORDED -> recorded.existsById(id);
            case LIVE -> live.existsById(id);
        };
        if (!exists) {
            throw new BroadcastNotFoundException();
        }
    }

    /**
     * 방송 소유자가 이 회원을 차단했으면 {@link InvalidCommentException}(SPEC-ugc-moderation.md 가정 3). 댓글 내용을 바꾸는 모든 경로
     * (작성·수정)가 거친다. 없는 방송이면 {@link BroadcastNotFoundException}.
     */
    private void requireNotBlockedByOwner(BroadcastKind kind, Long broadcastId, Long memberId) {
        if (blocks.isBlocked(ownerIdOf(kind, broadcastId), memberId)) {
            // 누가 막았는지는 적지 않는다. 다만 "이 방송"이라고는 알린다: 이유 없이 실패하면 같은 댓글을 계속 다시 보내게 된다
            throw new InvalidCommentException("이 방송에는 댓글을 쓸 수 없습니다.");
        }
    }

    /** 방송 소유자의 회원 번호. 소유자 없는 방송(회원 기능 이전 데이터)이면 null, 없는 방송이면 {@link BroadcastNotFoundException}. */
    private Long ownerIdOf(BroadcastKind kind, Long id) {
        Member owner = switch (kind) {
            case RECORDED -> recorded.findById(id).orElseThrow(BroadcastNotFoundException::new).getOwner();
            case LIVE -> live.findById(id).orElseThrow(BroadcastNotFoundException::new).getOwner();
        };
        return owner == null ? null : owner.getId();
    }

    private static CommentView view(Comment c, Long viewerId) {
        return new CommentView(c.getId(), c.getAuthor().getNickname(), c.getBody(), c.getCreatedAt(),
                c.getUpdatedAt(), c.getAuthor().getId().equals(viewerId));
    }

    /** 작성·수정이 같이 쓰는 본문 규칙: 비어 있지 않음, 길이, 금지어(SPEC-ugc-moderation.md 가정 4). */
    private String validBody(String body) {
        if (body == null || body.isBlank()) {
            throw new InvalidCommentException("댓글 내용을 입력해 주세요.");
        }
        if (body.length() > Comment.MAX_BODY_LENGTH) {
            throw new InvalidCommentException("댓글은 " + Comment.MAX_BODY_LENGTH + "자 이하로 입력해 주세요.");
        }
        if (bannedWords.containsIn(body)) {
            throw new InvalidCommentException(bannedWords.rejectionMessage());
        }
        return body;
    }
}
