package kr.devcourse.chzzk.moderation;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * 금지어 검사(SPEC-ugc-moderation.md 가정 4): 대소문자·공백을 무시한 포함 검사, 단어를 드러내지 않는 안내 문구,
 * 그리고 공백을 지우고 비교하는 방식 때문에 정상 문장이 걸리지 않는지(오탐) 확인한다.
 */
class BannedWordsTest {

    /** 실제 목록 파일과 같은 형식: 주석(#)·빈 줄·앞뒤 공백·대문자가 섞여 있다. */
    BannedWords words = new BannedWords(List.of("# 주석은 무시", "", "  FUCK ", "씨발", "개 새끼"), "support@zoek.im");

    @Test
    void 목록의_단어가_들어_있으면_걸린다() {
        assertThat(words.containsIn("이건 fuck 이다")).isTrue();
        assertThat(words.containsIn("아 씨발 진짜")).isTrue();
    }

    @Test
    void 대소문자와_공백을_섞어도_걸린다() {
        assertThat(words.containsIn("FuCk")).isTrue();
        assertThat(words.containsIn("f u c k")).isTrue();
        assertThat(words.containsIn("씨\t발")).isTrue();
        // 목록 쪽 공백도 지우고 비교한다("개 새끼" → "개새끼").
        assertThat(words.containsIn("개새끼")).isTrue();
        // 한 글자씩 떼어 쓴 것은 앞뒤 문장이 있어도 붙여 본다.
        assertThat(words.containsIn("아 씨 발 진짜")).isTrue();
    }

    @Test
    void 한_글자끼리가_아닌_띄어쓰기는_지우지_않아_낱말을_넘나드는_오탐이_없다() {
        BannedWords cross = new BannedWords(List.of("강간", "병신", "씨팔", "씨발"), "support@zoek.im");
        // 공백을 모두 지우면 "한강간다"·"물병신기하다"·"아저씨팔이" 가 되어 걸린다.
        assertThat(cross.containsIn("한강 간다")).isFalse();
        assertThat(cross.containsIn("물병 신기하다")).isFalse();
        assertThat(cross.containsIn("아저씨 팔이 아파요")).isFalse();
        // 한쪽만 한 글자("발")인 경우도 붙이지 않는다.
        assertThat(cross.containsIn("아저씨 발 냄새")).isFalse();
    }

    @Test
    void 보이지_않는_서식_문자를_끼워도_걸린다() {
        // 제로폭 공백(U+200B)·제로폭 연결자(U+200D)·BOM(U+FEFF)은 \s 에 걸리지 않고 NFKC 도 지우지 않는다.
        assertThat(words.containsIn("fu\u200Bck")).isTrue();
        assertThat(words.containsIn("씨\u200D발")).isTrue();
        assertThat(words.containsIn("\uFEFFf\uFEFFu\uFEFFc\uFEFFk")).isTrue();
    }

    @Test
    void 전각_영문으로_바꿔_써도_걸린다() {
        // NFKC 정규화: 전각 ＦＵＣＫ 는 반각 FUCK 와 같게 본다.
        assertThat(words.containsIn("ＦＵＣＫ")).isTrue();
    }

    @Test
    void 정상_입력과_빈_값은_걸리지_않는다() {
        assertThat(words.containsIn("오늘 모닥불 방송합니다")).isFalse();
        assertThat(words.containsIn("")).isFalse();
        assertThat(words.containsIn(null)).isFalse();
    }

    @Test
    void 주석과_빈_줄은_금지어가_아니다() {
        // 빈 줄이 금지어로 들어가면 모든 입력이 걸린다.
        assertThat(words.containsIn("아무 말")).isFalse();
        assertThat(words.containsIn("# 주석은 무시")).isFalse();
    }

    @Test
    void 안내_문구는_어느_단어인지_보여_주지_않고_연락처를_알린다() {
        String message = words.rejectionMessage();
        assertThat(message).isEqualTo("사용할 수 없는 표현이 있습니다. 잘못 걸렸다면 support@zoek.im으로 알려 주세요");
        assertThat(message.toLowerCase()).doesNotContain("fuck", "씨발", "새끼");
    }

    /** 실제 목록(resources/moderation/banned-words.txt)으로 오탐을 확인한다. 공백을 지우면 낱말 경계가 사라지기 때문이다. */
    @Test
    void 실제_목록은_흔한_정상_문장을_막지_않는다() {
        BannedWords real = BannedWords.fromClasspath("support@zoek.im");
        List<String> normal = List.of(
                "시발역에서 출발합니다",          // 시발(始發)
                "보지 마세요", "잠을 자지 않았다",  // 동사 활용
                "애자일 개발 이야기",              // 애자일
                "강아지 새끼가 태어났어요",          // 새끼(동물)
                "미친 듯이 재밌다",
                "Essex grape juice cocktail", "Scunthorpe", "Moby Dick", "peacock",
                "모닥불", "불멍", "타닥타닥",
                // 낱말 사이 띄어쓰기를 넘나드는 경우(스펙 가정 4)
                "한강 간다", "물병 신기하다", "아저씨 바보", "아저씨 팔이 아파요", "아저씨 발 냄새",
                // 낱말 안에 들어 있는 경우
                "Slutsky 의 경제학", "씨바스 리갈", "a niggardly budget");
        for (String text : normal) {
            assertThat(real.containsIn(text)).as(text).isFalse();
        }
        // 목록이 비어 있지 않은지(파일을 못 읽으면 모든 검사가 통과해 버린다)
        assertThat(real.containsIn("fuck")).isTrue();
        assertThat(real.containsIn("병신")).isTrue();
    }
}
