package kr.devcourse.chzzk.moderation;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/**
 * 금지어 필터(SPEC-ugc-moderation.md 가정 4). resources/moderation/banned-words.txt 의 단어가 입력에 들어 있는지 본다.
 * 대소문자와 띄어쓰기 우회("F u C k", "씨 발")를 무시한 포함 검사다. 완벽한 필터는 아니고 신고·운영자 처리와 함께 쓰는 첫 거름망이다.
 *
 * <p>moderation 은 아래 층이라 어떤 도메인도 import 하지 않는다(CODING_STANDARDS.md 모듈 경계).
 * 댓글·방송·라이브·회원 서비스가 저장하기 전에 이 클래스를 부른다.
 */
@Component
public class BannedWords {

    static final String LIST_PATH = "moderation/banned-words.txt";

    /** 정규화한 금지어. 공백을 지운 형태라 입력도 같은 방식으로 정규화해 비교한다. */
    private final List<String> words;
    private final String rejectionMessage;

    /** 운영 경로: 클래스패스의 목록 파일을 읽는다. 연락처는 처리방침과 같은 설정을 쓴다(legal 패키지를 import 하지 않으려고 설정 값을 직접 받음). */
    @Autowired
    BannedWords(@Value("${chzzk.legal.contact-email}") String contactEmail) {
        this(readList(), contactEmail);
    }

    /**
     * @param lines        목록 파일의 줄. '#' 으로 시작하는 줄과 빈 줄은 무시한다
     * @param contactEmail 오탐 신고를 받을 이메일(안내 문구에 들어감)
     */
    BannedWords(List<String> lines, String contactEmail) {
        this.words = lines.stream()
                .filter(line -> !line.strip().startsWith("#"))
                // 목록의 단어는 공백 없이 비교한다(입력 쪽은 normalize 가 한 글자끼리 띄운 것만 붙인다).
                .map(line -> normalize(line).replace(" ", ""))
                // 빈 문자열이 금지어로 들어가면 모든 입력이 걸리므로 반드시 뺀다.
                .filter(word -> !word.isEmpty())
                .distinct()
                .toList();
        // 어느 단어에 걸렸는지는 보여 주지 않는다: 알려 주면 그 단어만 피해 가는 법을 배운다(스펙 Boundaries Never).
        // 닉네임이 걸리면 가입을 못 하므로 오탐을 알릴 곳을 함께 적는다.
        this.rejectionMessage = "사용할 수 없는 표현이 있습니다. 잘못 걸렸다면 " + contactEmail + "으로 알려 주세요";
    }

    /** 실제 목록 파일로 만든다(테스트에서 오탐 확인용). */
    static BannedWords fromClasspath(String contactEmail) {
        return new BannedWords(readList(), contactEmail);
    }

    /** 입력에 금지어가 하나라도 들어 있으면 true. null 이나 빈 값은 false. */
    public boolean containsIn(String text) {
        if (text == null || text.isEmpty()) {
            return false;
        }
        String normalized = normalize(text);
        return words.stream().anyMatch(normalized::contains);
    }

    /** 거절할 때 사용자에게 보여 줄 문구. 걸린 단어는 들어 있지 않다. */
    public String rejectionMessage() {
        return rejectionMessage;
    }

    /**
     * 비교용 정규화: NFKC(전각 ＦＵＣＫ → FUCK), 소문자, 서식 문자(\p{Cf}: 제로폭 공백·연결자, BOM 등) 제거,
     * 그리고 <b>한 글자와 한 글자 사이의 띄어쓰기만</b> 지운다.
     *
     * <p>띄어쓰기를 모두 지우면 낱말 경계가 사라져 "한강 간다"가 "한강간다"(강간), "물병 신기하다"가 "물병신기하다"(병신)처럼 걸린다.
     * 한쪽만 한 글자여도 붙이면 "아저씨 발 냄새"가 "아저씨발냄새"로 걸린다(PR #100 리뷰 중 확인).
     * 띄어쓰기 우회는 "f u c k", "씨 발"처럼 글자를 하나씩 떼어 쓰는 모양이므로, 공백 양옆이 모두 한 글자일 때만 붙인다.
     * 대신 "씨 발놈"처럼 한쪽만 떼어 쓴 우회는 놓친다: 오탐(정상 닉네임 가입 거절)이 놓침보다 해롭다고 보고, 놓친 것은 신고로 잡는다.
     * 서식 문자는 화면에 보이지 않는 가장 쉬운 우회로라 항상 지운다.
     */
    static String normalize(String text) {
        String cleaned = Normalizer.normalize(text, Normalizer.Form.NFKC)
                .toLowerCase(Locale.ROOT)
                .replaceAll("\\p{Cf}+", "");
        List<String> tokens = Arrays.stream(cleaned.split("\\s+")).filter(t -> !t.isEmpty()).toList();
        StringBuilder joined = new StringBuilder();
        for (int i = 0; i < tokens.size(); i++) {
            if (i > 0 && !(isSingleChar(tokens.get(i - 1)) && isSingleChar(tokens.get(i)))) {
                joined.append(' ');
            }
            joined.append(tokens.get(i));
        }
        return joined.toString();
    }

    /** 코드 포인트 기준 한 글자인지(이모지 같은 보충 문자도 한 글자로 센다). */
    private static boolean isSingleChar(String token) {
        return token.codePointCount(0, token.length()) == 1;
    }

    private static List<String> readList() {
        try (InputStream in = new ClassPathResource(LIST_PATH).getInputStream()) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8).lines().toList();
        } catch (IOException e) {
            // 목록을 못 읽은 채로 뜨면 필터가 조용히 꺼진다. 기동을 실패시켜 바로 알 수 있게 한다.
            throw new UncheckedIOException("금지어 목록을 읽지 못했습니다: " + LIST_PATH, e);
        }
    }
}
