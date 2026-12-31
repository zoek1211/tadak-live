package kr.devcourse.chzzk.report;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import kr.devcourse.chzzk.member.MemberPrincipal;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.thymeleaf.context.LazyContextVariable;

/**
 * 운영자가 로그인해 있으면 모든 화면의 머리글이 처리 안 된 신고 수를 보여 줄 수 있게 요청 속성 `openReportCount` 에 싣는다
 * (SPEC-ugc-moderation.md 가정 7). 신고 알림 메일이 없으므로, 운영자가 평소처럼 사이트를 쓰다가 신고가 온 것을 알아채는 수단이다.
 * 운영자가 아니면 싣지 않아 머리글에 아무것도 그리지 않는다.
 *
 * <p>{@code @ModelAttribute} 로 하지 않는 이유는 CurrentMemberInterceptor 와 같다: 오류 안내 화면에는 실리지 않는다(#190).
 */
@Component
class OpenReportCountInterceptor implements HandlerInterceptor, WebMvcConfigurer {

    private final ReportService reports;
    private final ModerationProperties moderation;

    OpenReportCountInterceptor(ReportService reports, ModerationProperties moderation) {
        this.reports = reports;
        this.moderation = moderation;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this);
    }

    /** 운영자 판정은 메모리에서 끝나므로, 운영자가 아닌 요청에는 DB 조회가 늘지 않는다. */
    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (moderation.isAdmin(MemberPrincipal.current())) {
            // 인터셉터는 정적 파일과 JSON 요청에도 돈다. 머리글이 값을 읽을 때만 세게 미룬다(같은 화면에서 여러 번 읽어도 한 번만 센다)
            request.setAttribute("openReportCount", new LazyContextVariable<Long>() {
                @Override
                protected Long loadValue() {
                    return reports.openCount();
                }
            });
        }
        return true;
    }
}
