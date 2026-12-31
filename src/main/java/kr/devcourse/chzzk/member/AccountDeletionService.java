package kr.devcourse.chzzk.member;

import java.security.SecureRandom;
import java.util.Base64;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 회원 탈퇴: 내 방송·댓글을 지우고, 후원 기록은 남기되 회원을 알아볼 수 없게 바꾼다(SPEC-account-deletion.md, ADR 0005).
 * 다른 도메인은 member 를 import 하므로 여기서 직접 부르지 않고 {@link MemberDeleting} 이벤트로 알린다(순환 의존 방지).
 * 각 도메인의 동기 리스너가 같은 트랜잭션 안에서 자기 데이터를 정리하므로, 하나라도 실패하면 전부 되돌려진다.
 *
 * <p>검사({@link #delete})와 실행({@link #execute})을 나눈다. 비밀번호 없이 실행하는 진입점은 운영자 대리 탈퇴 하나뿐이다(스펙 가정 6).
 */
@Service
public class AccountDeletionService {

    /** 익명화 아이디 접두어. 가입 규칙(영문 소문자·숫자)이 하이픈을 받지 않아 가입 아이디와 겹치지 않는다. */
    static final String ANONYMOUS_PREFIX = "deleted-";
    /** 접두어 뒤의 무작위 글자 수. 접두어(8)와 합쳐 loginId 컬럼 길이(20)에 꼭 맞는다. */
    private static final int RANDOM_LENGTH = 12;
    private static final String RANDOM_CHARS = "abcdefghijklmnopqrstuvwxyz0123456789";
    /** 무작위 아이디가 이미 있으면 새 값으로 한 번 더 시도한다(36^12 가지라 두 번 겹칠 일은 사실상 없다). */
    private static final int MAX_ATTEMPTS = 2;

    private final MemberRepository members;
    private final RememberedLoginService rememberedLogins;
    private final PasswordEncoder passwordEncoder;
    private final ApplicationEventPublisher events;
    private final SecureRandom random = new SecureRandom();

    AccountDeletionService(MemberRepository members, RememberedLoginService rememberedLogins,
                           PasswordEncoder passwordEncoder, ApplicationEventPublisher events) {
        this.members = members;
        this.rememberedLogins = rememberedLogins;
        this.passwordEncoder = passwordEncoder;
        this.events = events;
    }

    /**
     * 비밀번호를 다시 확인한 뒤 탈퇴시킨다. 실패하면 아무것도 바꾸지 않는다.
     *
     * @throws WrongPasswordException 비밀번호가 맞지 않음(이미 탈퇴한 회원도 같다)
     * @throws MemberLockTimeoutException 같은 회원의 다른 처리가 끝나지 않아 회원 행을 제때 잠그지 못함(#179)
     */
    @Transactional
    public void delete(Long memberId, String rawPassword) {
        // execute 도 잠그지만 여기서부터 잠가 읽는다: 잠그지 않고 먼저 읽으면 execute 의 잠금이 그 옛 값을 돌려받는다(lockById 설명)
        Member member = members.lockById(memberId).orElseThrow(WrongPasswordException::new);
        // 이미 탈퇴한 회원은 해시가 버린 값이라 원래 맞지 않지만, 두 번 익명화하지 않게 먼저 거른다
        if (member.isDeleted() || rawPassword == null || !passwordEncoder.matches(rawPassword, member.getPasswordHash())) {
            throw new WrongPasswordException();
        }
        execute(memberId);
    }

    /**
     * 비밀번호를 확인하지 않고 탈퇴시킨다: 다른 도메인에 정리를 알리고(MemberDeleting) 회원을 익명화한다.
     * <strong>권한 검사는 부르는 쪽의 책임이다.</strong> 본인 탈퇴는 {@link #delete}를 쓰고, 이 메서드를 직접 부르는 곳은
     * 운영자 확인을 마친 대리 탈퇴(ugc-moderation)뿐이어야 한다.
     *
     * @throws MemberLockTimeoutException 같은 회원의 다른 처리가 끝나지 않아 회원 행을 제때 잠그지 못함(#179)
     */
    @Transactional
    public void execute(Long memberId) {
        // 리스너들이 방송 목록을 읽기 전에 회원 행을 잠근다: 동시에 만들던 방송은 이미 커밋돼 목록에 보이거나, 이 커밋을 기다렸다가 거절된다(#127)
        if (members.lockById(memberId).orElseThrow(() -> new IllegalStateException("탈퇴시킬 회원이 없습니다")).isDeleted()) {
            return;
        }
        // 정리를 먼저: 리스너는 아직 원래 회원 행을 본다. 리스너가 예외를 내면 여기서 멈추고 트랜잭션 전체가 되돌려진다
        events.publishEvent(new MemberDeleting(memberId));
        // 모든 기기의 로그인 유지 토큰을 지운다(ADR 0006). 같은 모듈의 데이터라 이벤트를 거치지 않는다
        rememberedLogins.forgetAll(memberId);
        // 리스너의 일괄 갱신이 영속성 컨텍스트를 비웠을 수 있어 다시 읽는다: 앞에서 읽은 엔티티가 분리됐다면 익명화가 저장되지 않는다
        Member member = members.findById(memberId).orElseThrow();
        member.anonymize(newAnonymousLoginId(), passwordEncoder.encode(randomSecret()));
        // 유니크 제약 위반 같은 문제를 커밋 때가 아니라 여기서 드러낸다
        members.flush();
    }

    /** 아직 쓰이지 않은 deleted-<무작위 12자>. 회원 번호를 쓰지 않는다(화면·로그에 DB 번호가 드러나지 않게). */
    private String newAnonymousLoginId() {
        for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
            StringBuilder id = new StringBuilder(ANONYMOUS_PREFIX);
            for (int i = 0; i < RANDOM_LENGTH; i++) {
                id.append(RANDOM_CHARS.charAt(random.nextInt(RANDOM_CHARS.length())));
            }
            // 제약 위반을 일으켜 트랜잭션을 망가뜨리기 전에 먼저 확인한다
            if (!members.existsByLoginId(id.toString())) {
                return id.toString();
            }
        }
        throw new IllegalStateException("익명화 아이디를 만들지 못했습니다");
    }

    /**
     * 버릴 무작위 비밀번호(32바이트). 이 값의 BCrypt 해시를 저장하므로 형식은 그대로라 로그인 비교가 경고를 남기지 않고,
     * 원래 값은 어디에도 남지 않아 어떤 비밀번호와도 맞지 않는다.
     */
    private String randomSecret() {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        return Base64.getEncoder().encodeToString(bytes);
    }
}
