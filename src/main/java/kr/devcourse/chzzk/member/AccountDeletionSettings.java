package kr.devcourse.chzzk.member;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 회원 탈퇴 기능이 켜졌는지(설정 chzzk.account.deletion-enabled, 기본 꺼짐). 이 설정은 여기서만 읽는다:
 * 내 정보 화면의 입구, 탈퇴 경로(꺼지면 404), 운영자 대리 탈퇴(꺼지면 거절), 처리방침·지원 페이지의 안내(legal)가 모두 이 빈을 보므로 서로 어긋나지 않는다.
 * 방송 정리(#68)·세션 끊기(#69)가 들어가기 전의 중간 상태가 공개되지 않게 꺼 두고, 마지막 작업(#70)에서 켠다(스펙 가정 5).
 */
@Component
public class AccountDeletionSettings {

    private final boolean enabled;

    AccountDeletionSettings(@Value("${chzzk.account.deletion-enabled:false}") boolean enabled) {
        this.enabled = enabled;
    }

    /** 탈퇴 기능이 켜졌으면 true. */
    public boolean enabled() {
        return enabled;
    }
}
