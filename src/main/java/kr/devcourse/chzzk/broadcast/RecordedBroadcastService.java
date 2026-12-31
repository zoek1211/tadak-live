package kr.devcourse.chzzk.broadcast;

import jakarta.persistence.EntityManager;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import kr.devcourse.chzzk.member.Member;
import kr.devcourse.chzzk.member.InactiveMemberException;
import kr.devcourse.chzzk.member.MemberLockTimeoutException;
import kr.devcourse.chzzk.member.MemberDeleting;
import kr.devcourse.chzzk.member.MemberService;
import kr.devcourse.chzzk.moderation.BannedWords;
import kr.devcourse.chzzk.video.VideoStorage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;

/** 녹화방송 모듈의 공개 인터페이스: 목록·조회·등록·수정·삭제. 수정·삭제는 소유자만 할 수 있다. */
@Service
public class RecordedBroadcastService {

    private static final Logger log = LoggerFactory.getLogger(RecordedBroadcastService.class);

    /** 업로드한 영상 파일. */
    public record Upload(InputStream content, String originalFilename) {
    }

    private final RecordedBroadcastRepository broadcasts;
    private final VideoStorage videoStorage;
    private final EntityManager entityManager;
    private final ApplicationEventPublisher events;
    private final BannedWords bannedWords;
    private final MemberService members;
    private final TransactionTemplate transaction;

    public RecordedBroadcastService(RecordedBroadcastRepository broadcasts, VideoStorage videoStorage,
                                    EntityManager entityManager, ApplicationEventPublisher events,
                                    BannedWords bannedWords, MemberService members, TransactionTemplate transaction) {
        this.broadcasts = broadcasts;
        this.videoStorage = videoStorage;
        this.entityManager = entityManager;
        this.events = events;
        this.bannedWords = bannedWords;
        this.members = members;
        this.transaction = transaction;
    }

    /** 최근 등록한 것이 먼저. */
    @Transactional(readOnly = true)
    public List<RecordedBroadcast> list() {
        return broadcasts.findAllByOrderByRegisteredAtDescIdDesc();
    }

    /** @throws RecordedBroadcastNotFoundException 없는 녹화방송 */
    @Transactional(readOnly = true)
    public RecordedBroadcast find(Long id) {
        return broadcasts.findById(id).orElseThrow(RecordedBroadcastNotFoundException::new);
    }

    /**
     * 없을 수도 있는 녹화방송을 찾는다. 없는 것이 오류가 아닌 곳(예: 소유자가 이미 지운 방송의 신고)에서 쓴다.
     * 다른 트랜잭션 안에서 {@link #find} 를 부르고 예외를 잡으면 안 된다: 예외가 이 서비스의 트랜잭션 경계를 넘는 순간
     * 함께 쓰는 트랜잭션이 취소로 표시돼, 잡아도 커밋할 때 UnexpectedRollbackException 이 난다.
     */
    @Transactional(readOnly = true)
    public Optional<RecordedBroadcast> findIfPresent(Long id) {
        return broadcasts.findById(id);
    }

    /**
     * 이 녹화방송의 소유자 회원 id. 소유자 없는 방송(회원 기능 이전 데이터)이면 비어 있다.
     * 후원처럼 다른 모듈이 "누가 소유자인가"를 물을 때 쓴다.
     *
     * @throws RecordedBroadcastNotFoundException 없는 녹화방송
     */
    @Transactional(readOnly = true)
    public Optional<Long> ownerIdOf(Long id) {
        Member owner = find(id).getOwner();
        return owner == null ? Optional.empty() : Optional.of(owner.getId());
    }

    /**
     * 회원이 녹화방송을 등록한다. 영상은 업로드 파일과 외부 주소 중 정확히 하나여야 한다.
     *
     * @param upload 업로드 영상(없으면 null)
     * @param videoUrl 외부 영상 주소(없으면 null이나 빈 값)
     * @throws InvalidRegistrationException 제목·영상 규칙 위반(제목 금지어 포함)
     * @throws InactiveMemberException 그 사이 탈퇴했거나 정지된 회원(#127)
     * @throws MemberLockTimeoutException 같은 회원의 다른 처리가 끝나지 않아 회원 행을 제때 잠그지 못함(#179)
     */
    public RecordedBroadcast register(Long memberId, String title, String videoUrl, Upload upload)
            throws IOException {
        boolean hasFile = upload != null;
        boolean hasUrl = videoUrl != null && !videoUrl.isBlank();
        if (hasFile == hasUrl) {
            throw new InvalidRegistrationException(hasFile
                    ? "영상 파일과 영상 주소 중 하나만 입력해 주세요."
                    : "영상 파일을 올리거나 영상 주소를 입력해 주세요.");
        }

        // 파일을 보관하기 전에 제목(길이·공백·금지어)부터 검사해 버려질 파일이 남지 않게 한다.
        String validTitle = RecordedBroadcast.validTitle(title);
        requireAllowedTitle(validTitle);
        RecordedBroadcast broadcast = hasFile
                ? RecordedBroadcast.withUploadedVideo(validTitle, videoStorage.store(upload.content(), upload.originalFilename()))
                : RecordedBroadcast.withExternalVideo(validTitle, videoUrl);
        // 콜백이 끝까지 갔는지. 실패가 커밋 전인지(확실히 저장되지 않음) 커밋 도중인지(알 수 없음) 가른다
        AtomicBoolean commitReached = new AtomicBoolean();
        try {
            // 메서드 전체가 아니라 저장만 트랜잭션으로 묶는다: 큰 영상 파일을 복사하는 동안 회원 행 잠금과 DB 연결을 붙잡지 않게
            return transaction.execute(status -> {
                members.requireActive(memberId);
                broadcast.assignOwner(entityManager.getReference(Member.class, memberId));
                // flush 까지 해서 저장 오류가 커밋 때가 아니라 여기서 나게 한다
                RecordedBroadcast saved = broadcasts.saveAndFlush(broadcast);
                commitReached.set(true);
                return saved;
            });
        } catch (RuntimeException | Error e) {
            if (hasFile) {
                cleanUpAfterFailure(broadcast.getVideoLocation(), commitReached.get(), e);
            }
            throw e;
        }
    }

    /**
     * 등록이 실패한 뒤 먼저 보관한 영상 파일을 정리한다. 파일은 롤백되지 않으므로 직접 지워야 한다(보상 처리).
     * 예외 종류로 가르지 않는다: 탈퇴·정지, 잠금 대기 초과, 저장 오류 모두 커밋 전이면 가리키는 방송이 없어 지워도 된다.
     *
     * <p>커밋을 시작한 뒤의 실패는 남긴다. 커밋 요청을 보낸 뒤 연결이 끊기면 DB 에는 저장됐을 수 있는데, 그때 지우면 영상 없는 방송이 된다.
     * 찌꺼기 파일은 로그를 보고 나중에 치울 수 있지만 지운 영상은 되살릴 수 없다.
     */
    private void cleanUpAfterFailure(String storedName, boolean commitReached, Throwable cause) {
        if (commitReached) {
            log.warn("녹화방송이 저장됐는지 알 수 없어 영상 파일을 남깁니다. 가리키는 방송이 없으면 지워도 됩니다: {}", storedName, cause);
            return;
        }
        discardVideoFile(storedName);
    }

    /**
     * 소유자가 제목을 고친다.
     *
     * @throws RecordedBroadcastNotFoundException 없는 녹화방송
     * @throws NotRecordedBroadcastOwnerException 소유자가 아님(소유자 없는 방송 포함)
     * @throws InvalidRegistrationException 제목 규칙 위반(금지어 포함)
     */
    @Transactional
    public void rename(Long id, Long memberId, String title) {
        RecordedBroadcast broadcast = findOwned(id, memberId);
        // 등록과 같은 순서: 길이·공백 규칙으로 다듬은 제목에 금지어 검사
        String validTitle = RecordedBroadcast.validTitle(title);
        requireAllowedTitle(validTitle);
        broadcast.rename(validTitle);
    }

    /** 제목에 금지어가 있으면 InvalidRegistrationException(수정 화면에서는 컨트롤러가 InvalidRenameException 으로 바꾼다). */
    private void requireAllowedTitle(String title) {
        if (bannedWords.containsIn(title)) {
            throw new InvalidRegistrationException(bannedWords.rejectionMessage());
        }
    }

    /**
     * 소유자가 녹화방송을 삭제한다. 같은 트랜잭션에서 삭제 이벤트를 내고(댓글 정리), 업로드 영상 파일은 커밋 뒤에 지운다.
     *
     * @throws RecordedBroadcastNotFoundException 없는 녹화방송
     * @throws NotRecordedBroadcastOwnerException 소유자가 아님(소유자 없는 방송 포함)
     */
    @Transactional
    public void delete(Long id, Long memberId) {
        remove(findOwned(id, memberId));
    }

    /**
     * 운영자가 신고된 녹화방송을 지운다(SPEC-ugc-moderation.md 가정 7). 소유자가 아니어도, 소유자 없는 옛 방송이어도 지운다:
     * 부르는 쪽(신고 모듈)이 운영자인지 먼저 확인한다. 지우는 방식은 소유자 삭제와 같다(댓글은 삭제 이벤트로, 영상 파일은 커밋 뒤).
     *
     * @return 지웠으면 true, 이미 없는 녹화방송이면 false(소유자가 먼저 지운 경우로, 오류가 아니다)
     */
    @Transactional
    public boolean deleteByAdmin(Long id) {
        Optional<RecordedBroadcast> broadcast = broadcasts.findById(id);
        broadcast.ifPresent(this::remove);
        return broadcast.isPresent();
    }

    /**
     * 회원이 탈퇴하면 그 회원의 녹화방송을 모두 지운다(SPEC-account-deletion.md 가정 2). 그 방송의 댓글은 삭제 이벤트로 함께 지워지고,
     * 영상 파일은 커밋 뒤에 지운다. 반드시 탈퇴 트랜잭션 안에서 돈다(MANDATORY): 새 트랜잭션을 열면 다른 정리가 실패해도
     * 이 삭제는 되돌려지지 않는다.
     */
    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    void onMemberDeleting(MemberDeleting event) {
        broadcasts.findAllByOwnerId(event.memberId()).forEach(this::remove);
    }

    /** 행을 지우고 삭제 이벤트(댓글 정리)를 낸다. 업로드 영상이면 커밋 뒤 파일 삭제를 예약한다. */
    private void remove(RecordedBroadcast broadcast) {
        broadcasts.delete(broadcast);
        events.publishEvent(new RecordedBroadcastDeleted(broadcast.getId()));
        if (broadcast.getVideoSource() == VideoSource.UPLOADED) {
            events.publishEvent(new UploadedVideoDiscarded(broadcast.getVideoLocation()));
        }
    }

    /**
     * 커밋된 뒤에만 영상 파일을 지운다. 커밋 전에 지웠다가 트랜잭션이 되돌려지면(예: 탈퇴 도중 다른 정리가 실패) DB 에는 방송이
     * 남는데 파일만 사라져 재생할 수 없게 된다. 반대로 커밋 뒤 파일 삭제가 실패하면 파일만 남는다(보이지 않는 찌꺼기라 덜 나쁘다).
     *
     * <p>실패는 여기서 잡아 어떤 파일이 남았는지 로그로 남긴다. 이미 커밋된 삭제를 되돌릴 수 없으니 던져도 할 일이 없고,
     * 스프링이 대신 잡아 주긴 하지만 그 로그에는 남은 파일 이름이 없어 나중에 치울 수 없다.
     */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void deleteVideoFile(UploadedVideoDiscarded discarded) {
        discardVideoFile(discarded.storedName());
    }

    /** 가리키는 방송이 없는 영상 파일을 지운다. 실패해도 던지지 않고 남은 파일 이름을 로그로 남긴다. */
    private void discardVideoFile(String storedName) {
        try {
            videoStorage.delete(storedName);
        } catch (RuntimeException e) {
            log.warn("가리키는 방송이 없는 영상 파일을 삭제하지 못해 파일이 남았습니다: {}", storedName, e);
        }
    }

    /** 지운 녹화방송의 업로드 영상(보관 파일 이름). 커밋 뒤 파일 삭제에만 쓰는 모듈 안 이벤트다. */
    record UploadedVideoDiscarded(String storedName) {
    }

    /** 소유자 확인을 거쳐 녹화방송을 찾는다. 수정 폼을 보여 줄 때도 쓴다. */
    @Transactional(readOnly = true)
    public RecordedBroadcast findOwned(Long id, Long memberId) {
        RecordedBroadcast broadcast = find(id);
        if (!broadcast.isOwnedBy(memberId)) {
            throw new NotRecordedBroadcastOwnerException();
        }
        return broadcast;
    }
}
