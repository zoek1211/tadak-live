package kr.devcourse.chzzk.report;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import kr.devcourse.chzzk.broadcast.RecordedBroadcast;
import kr.devcourse.chzzk.broadcast.RecordedBroadcastNotFoundException;
import kr.devcourse.chzzk.broadcast.RecordedBroadcastService;
import kr.devcourse.chzzk.comment.BroadcastKind;
import kr.devcourse.chzzk.comment.CommentService;
import kr.devcourse.chzzk.comment.CommentService.CommentSummary;
import kr.devcourse.chzzk.live.LiveBroadcast;
import kr.devcourse.chzzk.live.LiveBroadcastService;
import kr.devcourse.chzzk.member.Member;
import kr.devcourse.chzzk.member.MemberLockTimeoutException;
import kr.devcourse.chzzk.member.MemberService;
import org.hibernate.exception.ConstraintViolationException;
import kr.devcourse.chzzk.moderation.InvalidBlockException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 신고 모듈의 공개 인터페이스: 신고 대상 찾기와 신고 접수(SPEC-ugc-moderation.md 가정 1·2).
 *
 * <p>위 층 모듈이다: 댓글·방송·라이브 모듈에 "이 번호의 주인이 누구인가"를 묻는다. 반대로 그 모듈들은 신고를 모른다
 * (CODING_STANDARDS "모듈 경계").
 */
@Service
public class ReportService {

    /**
     * 신고하려는 대상. 주소의 종류·번호({@link ReportRequestType})를 실제 대상으로 바꾼 결과다.
     *
     * @param type        저장할 대상 종류
     * @param targetId    저장할 대상 번호(회원 신고면 회원 번호. 화면에 내보내지 않는다)
     * @param subjectId   대상의 주인(댓글 작성자·방송 소유자·회원 자신). 소유자 없는 옛 방송이면 null
     * @param preview     신고 화면에 보여 줄 대상 요약(댓글 본문·방송 제목·닉네임)
     * @param returnPath  신고한 뒤 돌아갈 화면
     * @param returnAnchor 돌아갈 화면 안의 위치(예: "#comments"). 없으면 빈 문자열
     */
    public record Target(ReportTargetType type, Long targetId, Long subjectId, String preview, String returnPath,
                         String returnAnchor) {

        /** 신고 접수 안내가 보이게 돌아갈 주소. */
        public String returnUrlAfterReport() {
            // 앵커(#comments)는 붙이지 않는다: 붙이면 화면이 댓글 위치로 내려가 맨 위의 접수 안내가 보이지 않는다
            return returnPath + "?reported";
        }

        /** 차단 안내가 보이게 돌아갈 주소. */
        public String returnUrlAfterBlock() {
            // 신고와 같은 이유로 앵커를 붙이지 않는다(맨 위의 안내가 보이게)
            return returnPath + "?blocked";
        }

        /** 신고(차단)하지 않고 돌아갈 주소. */
        public String returnUrl() {
            return returnPath + returnAnchor;
        }
    }

    /**
     * 운영자 화면에 보여 줄 처리 안 된 신고 한 건.
     *
     * @param targetLabel      대상 종류 이름(댓글·다시 보기·라이브 방송·회원)
     * @param gone             대상이 이미 사라졌는가(작성자가 지웠거나 회원이 탈퇴). 그러면 preview·link 는 null
     * @param preview          대상 요약(댓글 본문·방송 제목·닉네임)
     * @param link             대상을 볼 수 있는 화면. 회원 신고면 null
     * @param sameTargetCount  같은 대상의 처리 안 된 신고 수(이 신고 포함)
     * @param reporterNickname 신고한 회원. 운영자에게만 보인다(신고당한 사람에게는 알리지 않는다)
     * @param contentDeletable 지울 콘텐츠가 있는 종류인가(회원 신고는 아니다)
     * @param suspendable      이용 정지로 처리할 수 있는 종류인가(회원 신고만)
     */
    public record OpenReport(Long id, String targetLabel, boolean gone, String preview, String link, String reason,
                             String description, Instant createdAt, long sameTargetCount, String reporterNickname,
                             boolean contentDeletable, boolean suspendable) {
    }

    /** 대상이 아직 있을 때의 요약과 볼 수 있는 화면(회원이면 link 는 null). */
    private record Existing(String preview, String link) {
    }

    private final ReportRepository reports;
    private final MemberService members;
    private final CommentService comments;
    private final RecordedBroadcastService recordedBroadcasts;
    private final LiveBroadcastService liveBroadcasts;
    private final ModerationProperties moderation;

    ReportService(ReportRepository reports, MemberService members, CommentService comments,
                  RecordedBroadcastService recordedBroadcasts, LiveBroadcastService liveBroadcasts,
                  ModerationProperties moderation) {
        this.moderation = moderation;
        this.reports = reports;
        this.members = members;
        this.comments = comments;
        this.recordedBroadcasts = recordedBroadcasts;
        this.liveBroadcasts = liveBroadcasts;
    }

    /**
     * 신고 화면을 그리기 전에 대상을 찾고, 이 회원이 신고할 수 있는 대상인지 확인한다.
     *
     * @throws ReportTargetNotFoundException 없는 대상
     * @throws InvalidReportException        자기 콘텐츠이거나 이미 신고한 대상
     */
    @Transactional(readOnly = true)
    public Target prepare(ReportRequestType requestType, Long id, Long reporterId) {
        Target target = resolve(requestType, id);
        requireReportable(target, reporterId);
        return target;
    }

    /**
     * 신고를 접수한다.
     *
     * @param reasonName  사유({@link ReportReason} 이름). 고르지 않았으면 null
     * @param description 선택 설명. 비어 있으면 저장하지 않는다
     * @return 신고한 대상(돌아갈 화면을 정하는 데 쓴다)
     * @throws ReportTargetNotFoundException 없는 대상
     * @throws InvalidReportException        자기 콘텐츠, 이미 신고한 대상, 사유 없음, 설명이 너무 김
     */
    @Transactional
    public Target submit(ReportRequestType requestType, Long id, Long reporterId, String reasonName, String description) {
        Target target = prepare(requestType, id, reporterId);
        ReportReason reason = validReason(reasonName);
        String validDescription = validDescription(description);
        try {
            // 바로 flush 해서 유일 제약 위반을 이 메서드 안에서 잡는다: 커밋 때 터지면 500 이 된다
            reports.saveAndFlush(new Report(reporterId, target.type(), target.targetId(), reason, validDescription));
        } catch (DataIntegrityViolationException e) {
            // 같은 신고 두 건이 거의 동시에 오면 둘 다 위의 확인을 통과한다. 그때는 DB 유일 제약이 막는다.
            // 다른 제약 위반(NOT NULL, 길이 등)은 우리 쪽 버그이므로 "이미 신고함"으로 가리지 않고 그대로 던진다
            if (!isDuplicateReport(e)) {
                throw e;
            }
            throw new InvalidReportException(ALREADY_REPORTED);
        }
        return target;
    }

    /**
     * 번호가 가리키는 회원을 찾고, 이 회원이 차단할 수 있는 대상인지 본다. 차단 확인 화면, 웹의 차단, 앱의 차단 API 가 같은 검사를 쓴다.
     * 회원 번호를 화면에 내보내지 않으므로 차단도 신고처럼 댓글·방송 번호로 받는다(SPEC-ugc-moderation.md 가정 2).
     *
     * @param requestType 회원을 가리키는 종류(COMMENT_AUTHOR·BROADCAST_OWNER·LIVE_OWNER)
     * @return 대상 회원. {@code subjectId} 가 회원 번호, {@code preview} 가 닉네임
     * @throws ReportTargetNotFoundException 없는 댓글·방송이거나 소유자 없는 방송
     * @throws InvalidBlockException         회원을 가리키지 않는 종류이거나 나 자신
     */
    @Transactional(readOnly = true)
    public Target blockable(ReportRequestType requestType, Long id, Long blockerId) {
        Target target = resolve(requestType, id);
        if (target.type() != ReportTargetType.MEMBER) {
            // 화면의 링크는 회원을 가리키는 종류만 보낸다. 주소를 고쳐 콘텐츠 종류(COMMENT 등)를 보낸 경우다
            throw new InvalidBlockException("차단할 수 있는 대상이 아닙니다.");
        }
        if (target.subjectId().equals(blockerId)) {
            throw new InvalidBlockException("나 자신은 차단할 수 없습니다.");
        }
        return target;
    }

    /** 운영자가 아직 처리하지 않은 신고 수. */
    @Transactional(readOnly = true)
    public long openCount() {
        return reports.countByStatus(ReportStatus.OPEN);
    }

    /**
     * 이 무결성 위반이 "같은 회원이 같은 대상을 두 번 신고"(유일 제약 {@link Report#UNIQUE_REPORTER_TARGET})인가.
     * DB 마다 제약 이름의 대소문자나 뒤에 붙는 말이 달라(H2 는 대문자에 색인 이름을 덧붙인다) 포함 여부로 본다.
     */
    static boolean isDuplicateReport(DataIntegrityViolationException e) {
        for (Throwable cause = e; cause != null; cause = cause.getCause()) {
            if (cause instanceof ConstraintViolationException violation && violation.getConstraintName() != null
                    && violation.getConstraintName().toLowerCase(Locale.ROOT).contains(Report.UNIQUE_REPORTER_TARGET)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 처리 안 된 신고를 최신순으로 돌려준다. 운영자 화면용이다: 신고한 회원이 들어 있으므로 부르는 쪽이 운영자인지 먼저 확인한다.
     * 신고마다 대상과 신고자를 따로 조회한다. 신고는 하루 몇 건 수준이라 그대로 두고, 많아지면 종류별로 묶어 읽는다.
     */
    @Transactional(readOnly = true)
    public List<OpenReport> open() {
        List<Report> open = reports.findByStatusOrderByCreatedAtDescIdDesc(ReportStatus.OPEN);
        Map<String, Long> countByTarget = open.stream()
                .collect(Collectors.groupingBy(ReportService::targetKey, Collectors.counting()));
        return open.stream().map(report -> {
            Optional<Existing> existing = existing(report.getTargetType(), report.getTargetId());
            return new OpenReport(report.getId(), report.getTargetType().label(), existing.isEmpty(),
                    existing.map(Existing::preview).orElse(null), existing.map(Existing::link).orElse(null),
                    report.getReason().label(), report.getDescription(), report.getCreatedAt(),
                    countByTarget.get(targetKey(report)),
                    members.findById(report.getReporterId()).map(Member::getNickname).orElse("알 수 없음"),
                    report.getTargetType() != ReportTargetType.MEMBER, report.getTargetType() == ReportTargetType.MEMBER);
        }).toList();
    }

    /**
     * 운영자가 신고된 콘텐츠를 지우고 같은 대상의 신고를 함께 닫는다. 이미 지워진 대상이면 지울 것 없이 닫기만 한다.
     * 운영자 검사는 부르는 쪽(컨트롤러)이 한다. 다른 패키지에서는 부를 수 없다.
     *
     * @throws ReportNotFoundException          없는 신고이거나 이미 처리함
     * @throws UnsupportedReportActionException 회원 신고(지울 콘텐츠가 없다)
     */
    @Transactional
    void deleteContent(Long reportId) {
        List<Report> sameTarget = lockOpenSameTarget(reportId);
        Report report = sameTarget.get(0);
        // 방송을 지우면 댓글 정리는 방송 모듈이 내는 삭제 이벤트로 흐른다(방송 모듈은 댓글을 모른다)
        boolean deleted = switch (report.getTargetType()) {
            case COMMENT -> comments.deleteByAdmin(report.getTargetId());
            case RECORDED -> recordedBroadcasts.deleteByAdmin(report.getTargetId());
            case LIVE -> liveBroadcasts.deleteByAdmin(report.getTargetId());
            case MEMBER -> throw new UnsupportedReportActionException("회원 신고에는 지울 콘텐츠가 없습니다. 다른 처리를 골라 주세요.");
        };
        close(sameTarget, deleted ? ReportStatus.CONTENT_DELETED : ReportStatus.TARGET_GONE);
    }

    /**
     * 운영자가 문제 없다고 보고 같은 대상의 신고를 닫는다. 콘텐츠는 그대로 둔다. 대상이 이미 사라졌으면 그 사실로 닫는다.
     * 운영자 검사는 부르는 쪽(컨트롤러)이 한다.
     *
     * @throws ReportNotFoundException 없는 신고이거나 이미 처리함
     */
    @Transactional
    void dismiss(Long reportId) {
        List<Report> sameTarget = lockOpenSameTarget(reportId);
        Report report = sameTarget.get(0);
        boolean gone = existing(report.getTargetType(), report.getTargetId()).isEmpty();
        close(sameTarget, gone ? ReportStatus.TARGET_GONE : ReportStatus.DISMISSED);
    }

    /**
     * 운영자가 신고된 회원의 이용을 정지하고 그 회원에 대한 신고를 함께 닫는다(SPEC-ugc-moderation.md 가정 7).
     * 정지된 회원은 로그인할 수 없고, 남은 세션이 끊기며, 방송 중이던 라이브가 끝난다(회원·라이브 모듈이 한다).
     * 그 회원의 콘텐츠는 지우지 않는다: 지울 것은 콘텐츠 신고에서 따로 처리한다.
     * 운영자 검사는 부르는 쪽(컨트롤러)이 한다.
     *
     * @return 정지된 회원의 번호(부르는 쪽이 감사 기록을 남기는 데 쓴다. 화면에는 내지 않는다).
     *         정지할 회원이 없어 신고만 닫았으면 비어 있다: 일어나지 않은 정지가 기록되지 않게 반환 타입으로 드러낸다
     * @throws ReportNotFoundException          없는 신고이거나 이미 처리함
     * @throws UnsupportedReportActionException 회원 신고가 아니거나, 대상이 운영자
     * @throws MemberLockTimeoutException       같은 회원의 다른 처리가 끝나지 않아 회원 행을 제때 잠그지 못함(#179). 신고 행을 기다리는 데에는 이 한도가 없다
     */
    @Transactional
    Optional<Long> suspendMember(Long reportId) {
        // 신고보다 회원 행을 먼저 잠근다: 탈퇴가 회원 → 신고 순서로 잠그므로, 반대로 잠그면 같은 회원의 탈퇴와 겹칠 때 교착한다(#127).
        // 대상은 신고가 생긴 뒤 바뀌지 않아 잠그기 전에 읽어도 된다
        reports.findById(reportId).filter(found -> found.getTargetType() == ReportTargetType.MEMBER)
                .ifPresent(found -> members.lock(found.getTargetId()));
        List<Report> sameTarget = lockOpenSameTarget(reportId);
        Report report = sameTarget.get(0);
        if (report.getTargetType() != ReportTargetType.MEMBER) {
            throw new UnsupportedReportActionException("이용 정지는 회원 신고에서만 할 수 있습니다. 콘텐츠 신고는 삭제나 문제 없음으로 처리해 주세요.");
        }
        Long memberId = report.getTargetId();
        // 운영자가 자기 자신(이나 다른 운영자)을 정지하면 신고를 처리할 사람이 없어지고, 화면으로는 되돌릴 수 없다(해제는 DB 에서만)
        boolean targetIsAdmin = members.findById(memberId)
                .filter(member -> moderation.isAdmin(member.getId(), member.getLoginId())).isPresent();
        if (targetIsAdmin) {
            throw new UnsupportedReportActionException("운영자는 정지할 수 없습니다. 운영자에서 빼려면 설정(CHZZK_ADMINS)을 바꿔 주세요.");
        }
        boolean suspended = members.suspend(memberId);
        // 평소에는 늘 정지된다: 회원이 탈퇴하면 탈퇴 리스너가 그 회원의 신고를 먼저 닫으므로, 탈퇴한 회원의 신고는 위 잠금 읽기에서 404 로 끝난다.
        // TARGET_GONE 쪽은 그 정리가 빠진 데이터를 만났을 때 신고가 영영 열려 있지 않게 하는 안전망이다
        close(sameTarget, suspended ? ReportStatus.MEMBER_SUSPENDED : ReportStatus.TARGET_GONE);
        // 감사 기록은 여기서 남기지 않는다: 이 줄은 커밋 전이라, 커밋이 실패하면 일어나지 않은 처분이 기록에 남는다. 컨트롤러가 커밋 뒤에 남긴다
        return suspended ? Optional.of(memberId) : Optional.empty();
    }

    /**
     * 대상이 이미 사라진 처리 안 된 신고를 한 번에 닫는다. 방송을 지우면 그 방송의 댓글도 함께 지워져(방송 모듈의 삭제 이벤트)
     * 그 댓글에 달린 신고가 "이미 삭제됨"으로 여러 건 남는데, 운영자가 하나씩 닫지 않게 한다.
     * 저절로 닫지 않고 목록에 보여 준 뒤 닫게 하는 이유: 신고당한 뒤 스스로 지운 경우도 운영자가 한 번은 보게 하려는 것이다.
     * 운영자 검사는 부르는 쪽(컨트롤러)이 한다.
     *
     * @return 닫은 신고 수
     */
    @Transactional
    int closeAllGone() {
        List<Report> gone = reports.findByStatusOrderByCreatedAtDescIdDesc(ReportStatus.OPEN).stream()
                .filter(report -> existing(report.getTargetType(), report.getTargetId()).isEmpty()).toList();
        // 잠그지 않는다. 그 사이 다른 처리가 이 신고를 닫고 커밋했다면 여기서 그 결과를 덮어쓴다(lost update):
        // close 의 "열려 있을 때만" 검사는 이 트랜잭션이 읽어 둔 값만 본다. 그래도 괜찮은 이유는 값이 같아서다:
        // 대상이 사라진 신고는 삭제·문제 없음·정지 어느 쪽으로 처리해도 TARGET_GONE 이다.
        // 결과가 달라질 수 있는 곳에는 이 방식(잠금 없이 읽고 닫기)을 쓰지 않는다: lockOpenSameTarget 으로 잠근다
        close(gone, ReportStatus.TARGET_GONE);
        return gone.size();
    }

    /**
     * 처리할 신고와 같은 대상의 처리 안 된 신고를 모두 잠가서 읽는다(이 신고 포함). 운영자 처리의 첫 단계다.
     *
     * <p>"열린 신고인지 확인 → 콘텐츠 삭제 → 닫기" 사이에 잠금이 없으면, 같은 대상을 거의 동시에 두 번 처리할 때(버튼 두 번 누름,
     * 같은 대상의 다른 신고를 동시에 처리) 둘 다 확인을 통과해 같은 콘텐츠를 두 번 지우려다 늦은 쪽이 500 이 되거나,
     * "문제 없음"과 "삭제"가 서로 덮어쓴다(check-then-act 경쟁). 잠가 두면 두 번째 요청은 첫 번째 커밋까지 기다렸다가
     * 열린 신고가 없는 것을 보고 "이미 처리함"(404)으로 끝난다. 운영자가 한두 명이라 기다림이 문제 될 일은 없다.
     *
     * @return 같은 대상의 열린 신고(모두 대상이 같다). reportId 의 신고가 반드시 들어 있다
     * @throws ReportNotFoundException 없는 신고이거나 이미 처리함
     */
    private List<Report> lockOpenSameTarget(Long reportId) {
        // 대상(종류·번호)은 신고가 생긴 뒤 바뀌지 않으므로 잠그기 전에 읽어도 된다. 상태는 아래 잠금 쿼리가 DB 에서 다시 본다
        Report report = reports.findById(reportId).orElseThrow(ReportNotFoundException::new);
        List<Report> open = reports.lockByTarget(report.getTargetType(), report.getTargetId(), ReportStatus.OPEN);
        if (open.stream().noneMatch(same -> same.getId().equals(reportId))) {
            throw new ReportNotFoundException();
        }
        return open;
    }

    /** 신고들을 같은 결과로 닫는다. 같은 대상의 신고를 함께 닫아 운영자가 같은 것을 여러 번 처리하지 않게 한다. */
    private static void close(List<Report> targets, ReportStatus result) {
        targets.forEach(report -> report.close(result));
    }

    private static String targetKey(Report report) {
        return report.getTargetType() + ":" + report.getTargetId();
    }

    /** 대상이 아직 있으면 그 요약. 지워졌거나 탈퇴했으면 비어 있다. */
    private Optional<Existing> existing(ReportTargetType type, Long targetId) {
        return switch (type) {
            case COMMENT -> comments.find(targetId)
                    .map(comment -> new Existing(comment.body(), broadcastPath(comment) + "#comments"));
            case RECORDED -> recordedBroadcasts.findIfPresent(targetId)
                    .map(broadcast -> new Existing(broadcast.getTitle(), "/broadcasts/" + targetId));
            case LIVE -> liveBroadcasts.find(targetId).map(live -> new Existing(live.getTitle(), "/live/" + targetId));
            case MEMBER -> members.findById(targetId).filter(member -> !member.isDeleted())
                    // 이미 정지된 회원을 또 신고한 경우(콘텐츠는 남아 있어 신고할 수 있다) 운영자가 알아보게 표시한다
                    .map(member -> new Existing(member.getNickname() + (member.isSuspended() ? " (이용 정지됨)" : ""), null));
        };
    }

    /** 회원이 한 신고를 모두 지운다(탈퇴: 그 회원의 데이터다). */
    @Transactional
    void deleteAllBy(Long reporterId) {
        reports.deleteByReporter(reporterId);
    }

    /**
     * 대상이 사라진 신고를 닫는다(예: 신고당한 회원의 탈퇴). 처리할 것이 없어졌으므로 운영자 목록에서 빠진다.
     * 운영자 처리와 같은 잠금으로 읽는다: 잠그지 않으면, 운영자가 그 회원을 정지한 처리(MEMBER_SUSPENDED)가 거의 동시에 커밋됐을 때
     * 여기서 읽어 둔 "열림"을 기준으로 TARGET_GONE 을 덮어쓴다. 잠가 두면 그 처리가 끝난 뒤 아직 열린 신고만 닫는다.
     */
    @Transactional
    void closeAsGone(ReportTargetType type, Long targetId) {
        close(reports.lockByTarget(type, targetId, ReportStatus.OPEN), ReportStatus.TARGET_GONE);
    }

    private static final String ALREADY_REPORTED = "이미 신고한 대상입니다. 운영자가 24시간 안에 확인합니다.";

    private void requireReportable(Target target, Long reporterId) {
        if (reporterId.equals(target.subjectId())) {
            throw new InvalidReportException("내 콘텐츠나 나 자신은 신고할 수 없습니다.");
        }
        if (reports.existsByReporterIdAndTargetTypeAndTargetId(reporterId, target.type(), target.targetId())) {
            throw new InvalidReportException(ALREADY_REPORTED);
        }
    }

    private Target resolve(ReportRequestType requestType, Long id) {
        return switch (requestType) {
            case COMMENT -> {
                CommentSummary comment = comment(id);
                yield new Target(ReportTargetType.COMMENT, comment.id(), comment.authorId(), comment.body(),
                        broadcastPath(comment), "#comments");
            }
            case COMMENT_AUTHOR -> {
                CommentSummary comment = comment(id);
                yield new Target(ReportTargetType.MEMBER, comment.authorId(), comment.authorId(),
                        comment.authorNickname(), broadcastPath(comment), "#comments");
            }
            case RECORDED -> {
                RecordedBroadcast broadcast = recorded(id);
                yield new Target(ReportTargetType.RECORDED, broadcast.getId(), idOf(broadcast.getOwner()),
                        broadcast.getTitle(), "/broadcasts/" + broadcast.getId(), "");
            }
            case BROADCAST_OWNER -> {
                RecordedBroadcast broadcast = recorded(id);
                yield member(broadcast.getOwner(), "/broadcasts/" + broadcast.getId());
            }
            case LIVE -> {
                LiveBroadcast live = live(id);
                yield new Target(ReportTargetType.LIVE, live.getId(), idOf(live.getOwner()), live.getTitle(),
                        "/live/" + live.getId(), "");
            }
            case LIVE_OWNER -> {
                LiveBroadcast live = live(id);
                yield member(live.getOwner(), "/live/" + live.getId());
            }
        };
    }

    private CommentSummary comment(Long id) {
        return comments.find(id).orElseThrow(ReportTargetNotFoundException::new);
    }

    private RecordedBroadcast recorded(Long id) {
        try {
            return recordedBroadcasts.find(id);
        } catch (RecordedBroadcastNotFoundException e) {
            throw new ReportTargetNotFoundException();
        }
    }

    private LiveBroadcast live(Long id) {
        return liveBroadcasts.find(id).orElseThrow(ReportTargetNotFoundException::new);
    }

    /** 방송 소유자를 회원 신고 대상으로 바꾼다. 소유자 없는 방송(회원 기능 이전 데이터)이면 신고할 회원이 없다. */
    private static Target member(Member owner, String returnPath) {
        if (owner == null) {
            throw new ReportTargetNotFoundException();
        }
        return new Target(ReportTargetType.MEMBER, owner.getId(), owner.getId(), owner.getNickname(), returnPath, "");
    }

    private static Long idOf(Member owner) {
        return owner == null ? null : owner.getId();
    }

    private static String broadcastPath(CommentSummary comment) {
        return (comment.kind() == BroadcastKind.LIVE ? "/live/" : "/broadcasts/") + comment.broadcastId();
    }

    private static ReportReason validReason(String reasonName) {
        for (ReportReason reason : ReportReason.values()) {
            if (reason.name().equals(reasonName)) {
                return reason;
            }
        }
        throw new InvalidReportException("신고 사유를 골라 주세요.");
    }

    private static String validDescription(String description) {
        if (description == null || description.isBlank()) {
            return null;
        }
        // 브라우저는 textarea 의 줄바꿈을 maxlength 에서는 1글자로 세고 보낼 때는 CRLF(2글자)로 바꾼다.
        // 줄바꿈을 LF 로 맞춘 뒤 세어야 화면에서 200자를 채운 설명이 서버에서 거절되지 않는다
        String trimmed = description.replace("\r\n", "\n").strip();
        if (trimmed.length() > Report.MAX_DESCRIPTION_LENGTH) {
            throw new InvalidReportException("설명은 " + Report.MAX_DESCRIPTION_LENGTH + "자 이하로 입력해 주세요.");
        }
        return trimmed;
    }
}
