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
import kr.devcourse.chzzk.member.MemberService;
import org.hibernate.exception.ConstraintViolationException;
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
            return returnPath + "?reported" + returnAnchor;
        }

        /** 신고하지 않고 돌아갈 주소. */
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
     */
    public record OpenReport(Long id, String targetLabel, boolean gone, String preview, String link, String reason,
                             String description, Instant createdAt, long sameTargetCount, String reporterNickname,
                             boolean contentDeletable) {
    }

    /** 대상이 아직 있을 때의 요약과 볼 수 있는 화면(회원이면 link 는 null). */
    private record Existing(String preview, String link) {
    }

    private final ReportRepository reports;
    private final MemberService members;
    private final CommentService comments;
    private final RecordedBroadcastService recordedBroadcasts;
    private final LiveBroadcastService liveBroadcasts;

    ReportService(ReportRepository reports, MemberService members, CommentService comments,
                  RecordedBroadcastService recordedBroadcasts, LiveBroadcastService liveBroadcasts) {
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
                    report.getTargetType() != ReportTargetType.MEMBER);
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
        Report report = openReport(reportId);
        // 방송을 지우면 댓글 정리는 방송 모듈이 내는 삭제 이벤트로 흐른다(방송 모듈은 댓글을 모른다)
        boolean deleted = switch (report.getTargetType()) {
            case COMMENT -> comments.deleteByAdmin(report.getTargetId());
            case RECORDED -> recordedBroadcasts.deleteByAdmin(report.getTargetId());
            case LIVE -> liveBroadcasts.deleteByAdmin(report.getTargetId());
            case MEMBER -> throw new UnsupportedReportActionException("회원 신고에는 지울 콘텐츠가 없습니다. 다른 처리를 골라 주세요.");
        };
        closeSameTarget(report, deleted ? ReportStatus.CONTENT_DELETED : ReportStatus.TARGET_GONE);
    }

    /**
     * 운영자가 문제 없다고 보고 같은 대상의 신고를 닫는다. 콘텐츠는 그대로 둔다. 대상이 이미 사라졌으면 그 사실로 닫는다.
     * 운영자 검사는 부르는 쪽(컨트롤러)이 한다.
     *
     * @throws ReportNotFoundException 없는 신고이거나 이미 처리함
     */
    @Transactional
    void dismiss(Long reportId) {
        Report report = openReport(reportId);
        boolean gone = existing(report.getTargetType(), report.getTargetId()).isEmpty();
        closeSameTarget(report, gone ? ReportStatus.TARGET_GONE : ReportStatus.DISMISSED);
    }

    private Report openReport(Long reportId) {
        return reports.findById(reportId).filter(report -> report.getStatus() == ReportStatus.OPEN)
                .orElseThrow(ReportNotFoundException::new);
    }

    /** 같은 대상의 처리 안 된 신고를 모두 같은 결과로 닫는다: 운영자가 같은 것을 여러 번 처리하지 않게. */
    private void closeSameTarget(Report report, ReportStatus result) {
        reports.findByTargetTypeAndTargetIdAndStatus(report.getTargetType(), report.getTargetId(), ReportStatus.OPEN)
                .forEach(same -> same.close(result));
    }

    private static String targetKey(Report report) {
        return report.getTargetType() + ":" + report.getTargetId();
    }

    /** 대상이 아직 있으면 그 요약. 지워졌거나 탈퇴했으면 비어 있다. */
    private Optional<Existing> existing(ReportTargetType type, Long targetId) {
        return switch (type) {
            case COMMENT -> comments.find(targetId)
                    .map(comment -> new Existing(comment.body(), broadcastPath(comment) + "#comments"));
            case RECORDED -> {
                try {
                    yield Optional.of(new Existing(recordedBroadcasts.find(targetId).getTitle(), "/broadcasts/" + targetId));
                } catch (RecordedBroadcastNotFoundException e) {
                    yield Optional.empty();
                }
            }
            case LIVE -> liveBroadcasts.find(targetId).map(live -> new Existing(live.getTitle(), "/live/" + targetId));
            case MEMBER -> members.findById(targetId).filter(member -> !member.isDeleted())
                    .map(member -> new Existing(member.getNickname(), null));
        };
    }

    /** 회원이 한 신고를 모두 지운다(탈퇴: 그 회원의 데이터다). */
    @Transactional
    void deleteAllBy(Long reporterId) {
        reports.deleteByReporter(reporterId);
    }

    /** 대상이 사라진 신고를 닫는다(예: 신고당한 회원의 탈퇴). 처리할 것이 없어졌으므로 운영자 목록에서 빠진다. */
    @Transactional
    void closeAsGone(ReportTargetType type, Long targetId) {
        reports.findByTargetTypeAndTargetIdAndStatus(type, targetId, ReportStatus.OPEN)
                .forEach(report -> report.close(ReportStatus.TARGET_GONE));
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
