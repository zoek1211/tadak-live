package kr.devcourse.chzzk.live;

import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import kr.devcourse.chzzk.member.Member;
import kr.devcourse.chzzk.member.InactiveMemberException;
import kr.devcourse.chzzk.member.MemberLockTimeoutException;
import kr.devcourse.chzzk.member.MemberDeleting;
import kr.devcourse.chzzk.member.MemberService;
import kr.devcourse.chzzk.member.MemberSuspended;
import kr.devcourse.chzzk.moderation.BannedWords;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Slice;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class LiveBroadcastService {

    /** 내 라이브 기록 한 쪽에 담는 라이브 수(#146). */
    private static final int HISTORY_PAGE_SIZE = 20;

    private final LiveBroadcastRepository broadcasts;
    private final ApplicationEventPublisher events;
    private final EntityManager entityManager;
    private final BannedWords bannedWords;
    private final MemberService members;

    public LiveBroadcastService(LiveBroadcastRepository broadcasts, ApplicationEventPublisher events,
                                EntityManager entityManager, BannedWords bannedWords, MemberService members) {
        this.broadcasts = broadcasts;
        this.events = events;
        this.entityManager = entityManager;
        this.bannedWords = bannedWords;
        this.members = members;
    }

    /**
     * 회원이 새 라이브 방송을 방송 중으로 시작한다. 시작한 회원이 소유자가 된다.
     * 회원 행을 잠그므로 같은 회원의 시작·탈퇴·정지는 순서대로 실행된다(#127). 자바 synchronized 는 쓰지 않는다:
     * 커밋 전에 풀리고 인스턴스가 여럿이면 서로 막지 못한다.
     *
     * @throws InactiveMemberException 그 사이 탈퇴했거나 정지된 회원
     * @throws MemberLockTimeoutException 같은 회원의 다른 처리가 끝나지 않아 회원 행을 제때 잠그지 못함(#179)
     * @throws LiveConflictException 그 회원이 이미 방송 중인 라이브를 가지고 있음
     */
    @Transactional
    public StartedLive start(String title, Long ownerId) {
        String validTitle = LiveBroadcast.validTitle(title);
        // 금지어는 엔티티의 길이 규칙과 달리 목록(스프링 빈)이 필요해 서비스에서 검사한다.
        if (bannedWords.containsIn(validTitle)) {
            throw new InvalidLiveStartException(bannedWords.rejectionMessage());
        }
        // 아래 "이미 방송 중" 확인보다 먼저 잠근다: 동시에 온 두 번째 시작이 첫 번째의 커밋을 기다렸다가 그 라이브를 보게 된다
        members.requireActive(ownerId);
        if (broadcasts.existsByOwnerIdAndStatus(ownerId, LiveStatus.ON_AIR)) {
            throw new LiveConflictException("이미 방송 중인 라이브가 있습니다. 종료한 뒤 다시 시작해 주세요.");
        }
        LiveBroadcast saved = broadcasts.save(new LiveBroadcast(validTitle, entityManager.getReference(Member.class, ownerId)));
        events.publishEvent(new LiveStarted(saved.getId()));
        return new StartedLive(saved.getId());
    }

    /** 방송 중이 먼저, 그다음 종료. 각 그룹은 최신순. 목록 API가 쓴다(명세상 종료도 넣는다, SPEC-broadcast-api.md). */
    public List<LiveBroadcast> list() {
        return broadcasts.findAllInListOrder();
    }

    /**
     * 방송 중인 라이브만 최신순으로. 웹 목록(/broadcasts)이 쓴다.
     * 끝난 라이브는 다시 볼 수 없어 웹 목록에 두지 않으므로(#136), 쌓이기만 하는 종료 행을 DB에서 읽지 않는다.
     */
    public List<LiveBroadcast> onAirList() {
        return broadcasts.findAllByStatusOrderByStartedAtDescIdDesc(LiveStatus.ON_AIR);
    }

    /**
     * 이 회원이 한 끝난 라이브를 최신순으로 한 쪽(20개). 내 라이브 기록 화면(/account/lives)이 쓴다(#144).
     * 웹 목록이 끝난 라이브를 숨기므로, 방송자가 자기 라이브의 시청 화면(삭제 버튼이 있는 곳)으로 가는 길은 여기뿐이다.
     * 그 쪽이 비어 있으면(마지막 쪽의 하나 남은 라이브를 지운 뒤 등) 내용이 있는 마지막 쪽을 준다. 실제로 준 쪽은 {@link Slice#getNumber()}.
     *
     * @param page 0부터 세는 쪽 번호(0 이상)
     */
    public Slice<LiveBroadcast> endedPageOf(Long memberId, int page) {
        // 시작 위치(쪽 x 크기)가 int 를 넘으면 JPA 조회가 예외를 던진다. 그만큼 뒤는 어차피 비어 있으니 넘지 않는 쪽으로 낮춘다
        int safePage = Math.min(page, Integer.MAX_VALUE / HISTORY_PAGE_SIZE - 1);
        Slice<LiveBroadcast> found = endedPage(memberId, safePage);
        if (found.hasContent() || safePage == 0) {
            return found;
        }
        // 개수는 빈 쪽을 열었을 때만 센다(보통 때는 조회 한 번으로 끝난다)
        long count = broadcasts.countByOwnerIdAndStatus(memberId, LiveStatus.ENDED);
        return endedPage(memberId, (int) (Math.max(count - 1, 0) / HISTORY_PAGE_SIZE));
    }

    private Slice<LiveBroadcast> endedPage(Long memberId, int page) {
        return broadcasts.findByOwnerIdAndStatusOrderByStartedAtDescIdDesc(
                memberId, LiveStatus.ENDED, PageRequest.of(page, HISTORY_PAGE_SIZE));
    }

    /**
     * 소유자가 라이브 방송을 종료한다. 이미 종료면 아무것도 바꾸지 않고 성공한다.
     *
     * @throws LiveNotFoundException 없는 라이브 방송
     * @throws NotLiveOwnerException 소유자가 아님(소유자 없는 기존 라이브 포함, 방송 상태는 그대로)
     */
    @Transactional
    public void end(Long id, Long memberId) {
        endAndAnnounce(findOwned(id, memberId));
    }

    /**
     * 소유자가 종료된 라이브 방송을 삭제한다.
     *
     * @throws LiveNotFoundException 없는 라이브 방송
     * @throws NotLiveOwnerException 소유자가 아님
     * @throws LiveConflictException 아직 방송 중
     */
    @Transactional
    public void delete(Long id, Long memberId) {
        LiveBroadcast broadcast = findOwned(id, memberId);
        if (broadcast.isOnAir()) {
            throw new LiveConflictException("방송 중인 라이브는 삭제할 수 없습니다. 먼저 종료해 주세요.");
        }
        broadcasts.delete(broadcast);
        events.publishEvent(new LiveDeleted(id));
    }

    /**
     * 운영자가 신고된 라이브 방송을 지운다(SPEC-ugc-moderation.md 가정 7). 방송 중이면 기존 종료 경로로 먼저 끝낸다:
     * 시청자 종료 알림과 다른 인스턴스로의 전파가 커밋 뒤에 그대로 따라온다. 소유자가 아니어도 지운다:
     * 부르는 쪽(신고 모듈)이 운영자인지 먼저 확인한다.
     *
     * @return 지웠으면 true, 이미 없는 라이브 방송이면 false(소유자가 먼저 지운 경우로, 오류가 아니다)
     */
    @Transactional
    public boolean deleteByAdmin(Long id) {
        Optional<LiveBroadcast> found = broadcasts.findById(id);
        found.ifPresent(this::endAndRemove);
        return found.isPresent();
    }

    /**
     * 회원이 탈퇴하면 그 회원의 라이브 방송을 모두 지운다(SPEC-account-deletion.md 가정 2·7). 방송 중이면 기존 종료 경로로 먼저 끝낸다:
     * 종료 이벤트(LiveEnded)를 내고, 시청자 알림과 다른 인스턴스로의 전파(SignalingHandler)는 커밋 뒤에 나가므로 되돌려지면 알림도 나가지 않는다.
     * 그 방송의 댓글은 삭제 이벤트(LiveDeleted)로 함께 지워진다. 반드시 탈퇴 트랜잭션 안에서 돈다(MANDATORY).
     */
    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    void onMemberDeleting(MemberDeleting event) {
        broadcasts.findAllByOwnerId(event.memberId()).forEach(this::endAndRemove);
    }

    /**
     * 회원의 이용이 정지되면 그 회원의 방송 중인 라이브를 끝낸다(SPEC-ugc-moderation.md 가정 7). 지우지는 않는다: 정지는 콘텐츠 삭제가 아니다.
     * 소유자가 끝낼 때와 같은 종료 경로라 시청자 알림과 다른 인스턴스로의 전파가 커밋 뒤에 따라오고, 방이 닫히며 방송자 연결도 닫힌다.
     * 반드시 정지 트랜잭션 안에서 돈다(MANDATORY): 정지가 되돌려지면 종료도 되돌려진다.
     */
    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    void onMemberSuspended(MemberSuspended event) {
        broadcasts.findAllByOwnerId(event.memberId()).forEach(this::endAndAnnounce);
    }

    /** 방송 중이면 끝내고(종료 이벤트), 행을 지우고 삭제 이벤트(댓글 정리)를 낸다. 탈퇴 정리와 운영자 삭제가 함께 쓴다. */
    private void endAndRemove(LiveBroadcast broadcast) {
        endAndAnnounce(broadcast);
        broadcasts.delete(broadcast);
        events.publishEvent(new LiveDeleted(broadcast.getId()));
    }

    /** 방송을 찾아 소유자인지 확인한다. 없으면 {@link LiveNotFoundException}, 소유자가 아니면 {@link NotLiveOwnerException}. */
    private LiveBroadcast findOwned(Long id, Long memberId) {
        LiveBroadcast broadcast = broadcasts.findById(id).orElseThrow(LiveNotFoundException::new);
        if (!broadcast.isOwnedBy(memberId)) {
            throw new NotLiveOwnerException();
        }
        return broadcast;
    }

    /**
     * 방송자 연결이 끊겨 종료한다. 없거나 이미 종료면 아무 일도 없다. 내부(시그널링)용.
     * 방송 중에서 종료로 바뀐 한 번만 종료 이벤트를 낸다(여러 인스턴스가 동시에 불러도 한 번).
     */
    @Transactional
    public void endByDisconnect(Long id) {
        if (broadcasts.endIfOnAir(id, Instant.now()) > 0) {
            events.publishEvent(new LiveEnded(id));
        }
    }

    /** 방송 중인 라이브 방송의 id. 클러스터 모드의 방송자 접속 유예 검사가 쓴다. 내부용. */
    @Transactional(readOnly = true)
    public List<Long> onAirIds() {
        return broadcasts.findAllByStatus(LiveStatus.ON_AIR).stream().map(LiveBroadcast::getId).toList();
    }

    /** 서비스가 다시 시작될 때 남아 있는 방송 중 라이브 방송을 모두 종료로 바꾼다. */
    @Transactional
    public int endAllOnAir() {
        List<LiveBroadcast> onAir = broadcasts.findAllByStatus(LiveStatus.ON_AIR);
        onAir.forEach(LiveBroadcast::end);
        return onAir.size();
    }

    /** 방송 중이었다면 종료로 바꾸고, 시청자에게 알릴 수 있도록 종료 이벤트를 낸다. */
    private void endAndAnnounce(LiveBroadcast broadcast) {
        if (broadcast.end()) {
            events.publishEvent(new LiveEnded(broadcast.getId()));
        }
    }

    public Optional<LiveBroadcast> find(Long id) {
        return broadcasts.findById(id);
    }

    /**
     * 이 라이브 방송의 소유자 회원 id. 소유자 없는 방송(회원 기능 이전 데이터)이면 비어 있다.
     * 후원처럼 다른 모듈이 "누가 소유자인가"를 물을 때 쓴다.
     *
     * @throws LiveNotFoundException 없는 라이브 방송
     */
    @Transactional(readOnly = true)
    public Optional<Long> ownerIdOf(Long id) {
        Member owner = broadcasts.findById(id).orElseThrow(LiveNotFoundException::new).getOwner();
        return owner == null ? Optional.empty() : Optional.of(owner.getId());
    }

    public record StartedLive(Long id) {
    }
}
