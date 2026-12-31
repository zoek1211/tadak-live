//! 메인 창의 웹뷰에 휴대폰·데스크톱이 함께 쓰는 규칙을 붙인다: 앱 바탕색, 초기화 스크립트, 이동 규칙.
//! 앱 창은 하나이고 그 창이 원격 웹 화면으로도 이동하므로, 어디로 이동해도 되는지를 여기서 정한다(판단은 nav_policy.rs).
use crate::APP_BACKGROUND_RGB;
use crate::nav_policy::{Decision, allowed_origins, decide};
use tauri::{App, Manager, Runtime, WebviewWindowBuilder};
use tauri_plugin_opener::OpenerExt;

/// 메인 창 빌더에 앱 바탕색·초기화 스크립트·이동 규칙을 붙인다. 플랫폼마다 다른 설정은 부르는 쪽이 더한다.
pub fn with_app_rules<'a, R: Runtime, M: Manager<R>>(
    app: &App<R>,
    builder: WebviewWindowBuilder<'a, R, M>,
) -> WebviewWindowBuilder<'a, R, M> {
    let allowed = allowed_origins(
        crate::server::api_base(),
        app.config().build.dev_url.as_ref(),
        // 개발 서버(pnpm tauri ios dev 는 기기에서 닿는 Mac 주소로 바꿔 넣는다)는 릴리스 빌드에 넣지 않는다
        cfg!(debug_assertions),
    );
    let handle = app.handle().clone();
    let (r, g, b) = APP_BACKGROUND_RGB;
    builder
        // 웹뷰 바탕색. 상태 표시줄·홈 바 쪽 띠와 당겼을 때 드러나는 영역, 화면을 옮기는 사이에 보이는 색이다. 지정하지 않으면
        // wry 가 시스템 바탕색(다크 모드 검정, 라이트 모드 흰색)을 써서 앱 배경과 다른 띠가 생긴다
        .background_color(tauri::window::Color(r, g, b, 0xff))
        .initialization_script(include_str!("external_links.js"))
        .on_navigation(move |url| match decide(url, &allowed) {
            // macOS 는 다른 사이트로 떠날 때 방송 중인지 WebKit 이 묻지 않아 여기서 묻는다(#195)
            #[cfg(target_os = "macos")]
            Decision::Allow => crate::leave_confirm::may_leave(url),
            #[cfg(not(target_os = "macos"))]
            Decision::Allow => true,
            Decision::OpenExternal(target) => {
                // 열지 못해도 웹뷰는 지금 페이지에 머문다(막다른 화면이 생기지 않음)
                let _ = handle.opener().open_url(target.as_str(), None::<&str>);
                false
            }
            Decision::Block => false,
        })
}
