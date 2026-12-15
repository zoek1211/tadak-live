package kr.devcourse.chzzk.legal;

import java.time.LocalDate;
import kr.devcourse.chzzk.member.AccountDeletionSettings;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 처리방침·지원 페이지가 설정에서 받는 값: 연락 이메일, 시행일, 탈퇴 기능 켜짐 여부, TURN 중계 서버 사용 여부.
 * 연락 이메일을 템플릿에 직접 쓰지 않는 이유는 주소가 바뀌어도 코드를 고치지 않고, 개인 메일이 저장소에 남지 않게 하기 위해서다.
 */
@Component
public class LegalProperties {

    private final String contactEmail;
    private final LocalDate effectiveDate;
    private final boolean deletionEnabled;
    private final boolean turnRelayEnabled;

    /**
     * @param contactEmail    문의·개인정보 보호책임자 이메일(chzzk.legal.contact-email)
     * @param effectiveDate   시행일, ISO 형식 yyyy-MM-dd(chzzk.legal.effective-date)
     * @param accountDeletion 탈퇴 기능 공개 여부. 설정을 따로 읽지 않고 회원 모듈의 빈을 본다: 내 정보 화면의 탈퇴 입구와 어긋나지 않게
     * @param turnUrl         TURN 서버 주소(chzzk.ice.turn-url). 비어 있지 않으면 라이브 영상이 중계 서버를 거칠 수 있다
     */
    LegalProperties(@Value("${chzzk.legal.contact-email}") String contactEmail,
                    @Value("${chzzk.legal.effective-date}") String effectiveDate,
                    AccountDeletionSettings accountDeletion,
                    @Value("${chzzk.ice.turn-url:}") String turnUrl) {
        // 빈 값이면 처리방침에 연락처가 없는 채로 공개되므로 기동할 때 바로 실패시킨다.
        if (contactEmail == null || contactEmail.isBlank()) {
            throw new IllegalStateException("chzzk.legal.contact-email 이 비어 있습니다");
        }
        this.contactEmail = contactEmail.strip();
        // 형식이 틀리면 DateTimeParseException 으로 기동 실패: 잘못된 시행일이 공개되는 것보다 낫다.
        this.effectiveDate = LocalDate.parse(effectiveDate.strip());
        this.deletionEnabled = accountDeletion.enabled();
        // 운영 설정(Secret)에 TURN 을 넣는 순간 처리방침도 따라 바뀌게, 문구를 고정하지 않고 같은 설정을 읽는다.
        this.turnRelayEnabled = turnUrl != null && !turnUrl.isBlank();
    }

    /** 문의·개인정보 보호책임자 연락 이메일. */
    public String contactEmail() {
        return contactEmail;
    }

    /** 페이지에 보일 시행일, 예: "2026년 12월 15일". */
    public String effectiveDateText() {
        return effectiveDate.getYear() + "년 " + effectiveDate.getMonthValue() + "월 " + effectiveDate.getDayOfMonth() + "일";
    }

    /** 탈퇴 기능이 켜졌으면 /account 로, 꺼졌으면 이메일 요청으로 안내한다(스펙 가정 4). */
    public boolean deletionEnabled() {
        return deletionEnabled;
    }

    /** TURN 중계 서버를 설정했으면 처리방침에 "영상·음성이 중계 서버를 거칠 수 있음"을 적는다. */
    public boolean turnRelayEnabled() {
        return turnRelayEnabled;
    }
}
