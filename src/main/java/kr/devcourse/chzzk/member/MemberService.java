package kr.devcourse.chzzk.member;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import kr.devcourse.chzzk.moderation.BannedWords;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** 회원 모듈의 공개 인터페이스. 가입 규칙(아이디·비밀번호·닉네임)을 이 모듈이 소유한다. */
@Service
public class MemberService {

    private static final Pattern LOGIN_ID = Pattern.compile("[a-z0-9]{4,20}");
    private static final int MIN_PASSWORD = 8;
    private static final int MIN_NICKNAME = 2;
    private static final int MAX_NICKNAME = 20;

    private final MemberRepository members;
    private final RememberedLoginService rememberedLogins;
    private final PasswordEncoder passwordEncoder;
    private final BannedWords bannedWords;
    private final ApplicationEventPublisher events;

    MemberService(MemberRepository members, RememberedLoginService rememberedLogins, PasswordEncoder passwordEncoder,
                  BannedWords bannedWords, ApplicationEventPublisher events) {
        this.members = members;
        this.rememberedLogins = rememberedLogins;
        this.passwordEncoder = passwordEncoder;
        this.bannedWords = bannedWords;
        this.events = events;
    }

    /**
     * 규칙을 검사하고 가입시킨다. 위반(닉네임 금지어 포함), 이용약관 미동의, 아이디 중복이면 InvalidSignUpException.
     * 동의 시각은 저장하지 않는다: 가입한 회원은 모두 동의했으므로 가입 시각으로 대신한다(SPEC-ugc-moderation.md Open Questions 1).
     *
     * @param agreedToTerms 가입 화면의 "이용약관에 동의합니다" 체크 여부. 화면의 required 는 우회할 수 있어 여기서 다시 확인한다
     */
    public Member signUp(String loginId, String password, String nickname, boolean agreedToTerms) {
        String nick = nickname == null ? "" : nickname.strip();
        List<String> reasons = new ArrayList<>();
        if (!isValidLoginId(loginId)) {
            reasons.add("아이디는 영문 소문자와 숫자 4~20자여야 합니다.");
        }
        if (password == null || password.length() < MIN_PASSWORD) {
            reasons.add("비밀번호는 8자 이상이어야 합니다.");
        }
        if (nick.length() < MIN_NICKNAME || nick.length() > MAX_NICKNAME) {
            reasons.add("닉네임은 2~20자여야 합니다.");
        }
        // 길이 오류와 따로 본다: 두 오류를 한 번에 보여 줘야 고친 뒤 또 거절당하지 않는다.
        // "탈퇴한 회원"은 탈퇴했다는 표시라 살아 있는 회원이 쓸 수 없다(익명화 아이디의 deleted- 와 같은 예약어). 띄어쓰기만 바꾼 것도 막는다
        if (nick.replaceAll("\\s", "").equals(Member.DELETED_NICKNAME.replaceAll("\\s", ""))) {
            reasons.add("쓸 수 없는 닉네임입니다. 다른 닉네임을 입력해 주세요.");
        }
        if (bannedWords.containsIn(nick)) {
            // 닉네임은 방송·댓글마다 보이므로 금지어를 막는다. 아이디는 화면에 보이지 않아 검사하지 않는다.
            reasons.add(bannedWords.rejectionMessage());
        }
        // 다른 입력 오류와 함께 한 번에 보여 주려고 같은 목록에 넣는다.
        if (!agreedToTerms) {
            reasons.add("이용약관에 동의해야 가입할 수 있습니다.");
        }
        if (reasons.isEmpty() && members.existsByLoginId(loginId)) {
            reasons.add("이미 사용 중인 아이디입니다.");
        }
        if (!reasons.isEmpty()) {
            throw new InvalidSignUpException(reasons);
        }
        try {
            return members.saveAndFlush(new Member(loginId, passwordEncoder.encode(password), nick));
        } catch (DataIntegrityViolationException e) {
            // 동시에 같은 아이디로 가입한 경우
            throw new InvalidSignUpException(List.of("이미 사용 중인 아이디입니다."));
        }
    }

    /**
     * 가입할 수 있는 로그인 아이디 모양인가(영문 소문자·숫자 4~20자). 규칙은 이 모듈이 소유하고, 다른 모듈은 이 메서드로만 확인한다:
     * 같은 규칙을 두 곳에 적으면 언젠가 어긋난다. 운영자 설정 검사(ModerationProperties)가 쓴다.
     */
    public static boolean isValidLoginId(String loginId) {
        return loginId != null && LOGIN_ID.matcher(loginId).matches();
    }

    /**
     * 회원의 이용을 정지한다(SPEC-ugc-moderation.md 가정 7). 정지된 회원은 로그인할 수 없고(MemberDetailsService),
     * 남은 세션은 다음 요청에서 끊기며(DeletedMemberFilter), 로그인 유지 토큰은 모두 지워진다(ADR 0006). 방송 중이던 라이브는 {@link MemberSuspended} 이벤트를 받은
     * 라이브 모듈이 같은 트랜잭션에서 끝낸다.
     * <strong>권한 검사는 부르는 쪽의 책임이다.</strong> 운영자 확인을 마친 신고 처리(report 모듈)만 불러야 한다.
     *
     * @return 정지된 상태가 됐으면 true(이미 정지된 회원 포함: 시각은 그대로 두고 이벤트만 다시 낸다). 없거나 탈퇴한 회원이면 false
     * @throws MemberLockTimeoutException 같은 회원의 다른 처리가 끝나지 않아 회원 행을 제때 잠그지 못함(#179)
     */
    @Transactional
    public boolean suspend(Long memberId) {
        // 라이브 모듈이 방송 목록을 읽기 전에 잠근다: 동시에 시작하던 라이브는 이미 커밋돼 목록에 보이거나, 이 커밋을 기다렸다가 거절된다(#127)
        Optional<Member> found = members.lockById(memberId).filter(member -> !member.isDeleted());
        if (found.isEmpty()) {
            return false;
        }
        // 이미 정지된 회원이면 처음 정지한 시각은 그대로 둔다(Member.suspend)
        found.get().suspend();
        // 정지를 풀었을 때 옛 쿠키가 되살아나지 않게, 막는 데 그치지 않고 지운다
        rememberedLogins.forgetAll(memberId);
        // 이벤트는 이미 정지된 회원에게도 다시 낸다: 정지된 회원에게 방송 중인 라이브가 남아 있더라도(예: 행 잠금이 없던 때에 남은 것)
        // 운영자가 정지를 한 번 더 눌러 끝낼 수 있다. 듣는 쪽(라이브 종료)은 이미 끝난 방송에 아무 일도 하지 않아 해가 없다
        events.publishEvent(new MemberSuspended(memberId));
        return true;
    }

    /**
     * 이 회원이 활동할 수 있는지(탈퇴·정지 아님) 회원 행을 잠그고 확인한다. 방송을 만드는 트랜잭션이 저장하기 전에 부른다(#127).
     * 세션 필터는 요청이 시작될 때 한 번만 보므로, 그 뒤에 커밋된 탈퇴·정지는 여기서 걸린다. 잠금은 부른 쪽 트랜잭션이 끝날 때까지
     * 이어져, 그 사이에 온 탈퇴·정지는 기다렸다가 새 방송까지 정리한다. 트랜잭션이 없으면 잠금이 바로 풀려 뜻이 없으므로 MANDATORY 다.
     *
     * @throws InactiveMemberException 탈퇴했거나 정지된 회원, 또는 없는 회원
     * @throws MemberLockTimeoutException 같은 회원의 다른 처리가 끝나지 않아 회원 행을 제때 잠그지 못함(#179)
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void requireActive(Long memberId) {
        members.lockById(memberId).filter(member -> !member.isDeleted() && !member.isSuspended())
                .orElseThrow(InactiveMemberException::new);
    }

    /**
     * 회원 행을 잠근다(없는 회원이면 아무 일도 없다). 회원과 다른 행을 함께 잠그는 트랜잭션이 <strong>회원을 먼저</strong> 잠글 때 쓴다:
     * 탈퇴가 회원 → 신고 순서로 잠그므로, 반대로 잠그는 곳이 있으면 서로를 기다리다 교착한다(#127).
     *
     * @throws MemberLockTimeoutException 같은 회원의 다른 처리가 끝나지 않아 회원 행을 제때 잠그지 못함(#179)
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void lock(Long memberId) {
        members.lockById(memberId);
    }

    /**
     * 여러 회원의 닉네임을 한 번의 조회로 읽는다(회원 번호 → 닉네임). 목록을 그릴 때 한 명씩 조회하지 않게(N+1) 쓴다.
     * 없는 번호는 결과에 들어 있지 않다.
     */
    public Map<Long, String> nicknamesOf(Collection<Long> memberIds) {
        return members.findAllById(memberIds).stream().collect(Collectors.toMap(Member::getId, Member::getNickname));
    }

    public Optional<Member> findByLoginId(String loginId) {
        return members.findByLoginId(loginId);
    }

    public Optional<Member> findById(Long id) {
        return members.findById(id);
    }
}
