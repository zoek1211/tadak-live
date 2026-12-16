package kr.devcourse.chzzk.report;

import java.util.Locale;
import kr.devcourse.chzzk.broadcast.RecordedBroadcast;
import kr.devcourse.chzzk.broadcast.RecordedBroadcastNotFoundException;
import kr.devcourse.chzzk.broadcast.RecordedBroadcastService;
import kr.devcourse.chzzk.comment.BroadcastKind;
import kr.devcourse.chzzk.comment.CommentService;
import kr.devcourse.chzzk.comment.CommentService.CommentSummary;
import kr.devcourse.chzzk.live.LiveBroadcast;
import kr.devcourse.chzzk.live.LiveBroadcastService;
import kr.devcourse.chzzk.member.Member;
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

    private final ReportRepository reports;
    private final CommentService comments;
    private final RecordedBroadcastService recordedBroadcasts;
    private final LiveBroadcastService liveBroadcasts;

    ReportService(ReportRepository reports, CommentService comments, RecordedBroadcastService recordedBroadcasts,
                  LiveBroadcastService liveBroadcasts) {
        this.reports = reports;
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
