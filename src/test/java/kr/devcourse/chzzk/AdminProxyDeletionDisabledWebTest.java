package kr.devcourse.chzzk;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.file.Path;
import kr.devcourse.chzzk.member.MemberService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.context.WebApplicationContext;

/**
 * 탈퇴 기능 스위치(chzzk.account.deletion-enabled)가 꺼져 있을 때의 운영자 대리 탈퇴. 스위치는 탈퇴 처리에 문제가 생겼을 때 내리는
 * 킬 스위치라, 비밀번호 확인도 없는 이 입구가 스위치를 우회하면 안 된다. 다른 운영자 테스트(AdminReportWebTest)는 스위치를 켜고 돌므로
 * 꺼진 경우만 따로 띄운다. 운영자는 이 클래스의 빈 DB 에서 처음 가입한 회원(번호 1)이다.
 */
@SpringBootTest(properties = {"chzzk.moderation.admins=1:adminone", "chzzk.account.deletion-enabled=false"})
class AdminProxyDeletionDisabledWebTest {

    @TempDir
    static Path dataDir;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("chzzk.data-dir", dataDir::toString);
    }

    @Autowired
    WebApplicationContext context;
    @Autowired
    MemberService members;

    @Test
    void 탈퇴_기능이_꺼져_있으면_정지된_회원도_대리_탈퇴되지_않는다() throws Exception {
        MockMvc mvc = TestWeb.mvc(context);
        MockHttpSession admin = signUp(mvc, "adminone", "운영자");
        signUp(mvc, "switchoff1", "스위치꺼짐");
        // 이 테스트의 전제: 빈 DB 에서 처음 가입한 회원이 운영자 설정의 번호 1 이다
        assertThat(members.findByLoginId("adminone").orElseThrow().getId()).isEqualTo(1L);
        members.suspend(members.findByLoginId("switchoff1").orElseThrow().getId());

        String html = mvc.perform(post("/admin/members/delete").session(admin)
                        .param("loginId", "switchoff1").param("confirm", "true"))
                .andExpect(status().isBadRequest()).andReturn().getResponse().getContentAsString();

        assertThat(html).contains("탈퇴 기능이 꺼져 있어");
        assertThat(members.findByLoginId("switchoff1")).isPresent();
    }

    private static MockHttpSession signUp(MockMvc mvc, String loginId, String nickname) throws Exception {
        return (MockHttpSession) mvc.perform(post("/signup").param("loginId", loginId).param("password", "password1")
                        .param("nickname", nickname).param("agreeTerms", "true"))
                .andExpect(status().is3xxRedirection())
                .andReturn().getRequest().getSession(false);
    }
}
