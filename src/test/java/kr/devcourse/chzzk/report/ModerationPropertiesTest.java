package kr.devcourse.chzzk.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** 운영자 설정(SPEC-ugc-moderation.md 가정 6): {@code 회원 번호:로그인 아이디} 쌍 읽기와 판정. 스프링 없이 본다. */
class ModerationPropertiesTest {

    @Test
    void 번호와_아이디가_둘_다_맞아야_운영자다() {
        ModerationProperties properties = new ModerationProperties("12:zoe, 30:other");

        assertThat(properties.isAdmin(12L, "zoe")).isTrue();
        assertThat(properties.isAdmin(30L, "other")).isTrue();
        // 번호만 맞음: DB 를 새로 만들어 번호가 다시 매겨졌을 때
        assertThat(properties.isAdmin(12L, "stranger")).isFalse();
        // 아이디만 맞음: 운영자가 탈퇴해 풀린 아이디로 누가 새로 가입했을 때
        assertThat(properties.isAdmin(13L, "zoe")).isFalse();
        // 쌍을 엇갈려 맞춰도 안 된다
        assertThat(properties.isAdmin(12L, "other")).isFalse();
        assertThat(properties.isAdmin(null, "zoe")).isFalse();
        assertThat(properties.isAdmin(12L, null)).isFalse();
    }

    @Test
    void 비로그인은_운영자가_아니다() {
        assertThat(new ModerationProperties("12:zoe").isAdmin(null)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   "})
    void 빈_값이면_운영자가_없다(String empty) {
        assertThat(new ModerationProperties(empty).isAdmin(1L, "zoe")).isFalse();
    }

    /**
     * 형식이 틀리면 생성자가 실패한다. 이 클래스는 스프링 빈(@Component)이라 생성자 실패가 곧 앱 기동 실패다:
     * 조용히 "운영자 없음"으로 뜨면 신고를 처리할 사람이 없다는 것을 아무도 모른다.
     */
    @ParameterizedTest
    @ValueSource(strings = {"zoe", "12", "12:", ":zoe", "abc:zoe", "0:zoe", "-1:zoe", "12:zoe:extra", "12:zoe,", "12:zoe,,30:other",
            "12:zoe;30:other"})
    void 형식이_틀리면_앱이_뜨지_않게_실패한다(String malformed) {
        assertThatThrownBy(() -> new ModerationProperties(malformed))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("CHZZK_ADMINS");
    }

    @Test
    void 같은_회원_번호를_두_번_적으면_실패한다() {
        assertThatThrownBy(() -> new ModerationProperties("12:zoe,12:other")).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void 오류_문구에_설정_값을_그대로_싣지_않는다() {
        assertThatThrownBy(() -> new ModerationProperties("77:secretadmin,broken"))
                .hasMessageNotContaining("77").hasMessageNotContaining("secretadmin").hasMessageNotContaining("broken");
    }
}
