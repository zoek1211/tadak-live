//! 메인 창의 웹뷰에 휴대폰·데스크톱이 함께 쓰는 규칙을 붙인다: 앱 바탕색, 초기화 스크립트, 이동 규칙.
//! 앱 창은 하나이고 그 창이 원격 웹 화면으로도 이동하므로, 어디로 이동해도 되는지를 여기서 정한다(판단은 nav_policy.rs).
use crate::APP_BACKGROUND_RGB;
use crate::nav_policy::{Decision, allowed_origins, decide};
use tauri::{App, Manager, Runtime, WebviewWindowBuilder};
use tauri_plugin_opener::OpenerExt;

/// 서버 주소 기본값. 프런트엔드(config.ts)와 같은 값이고, 빌드할 때 VITE_TADAK_API_BASE 로 바꾼다.
const DEFAULT_API_BASE: &str = "https://tadak.zoek.im";

/// 이 빌드가 보는 서버 주소.
fn api_base() -> &'static str {
    // 함정: Vite 는 VITE_TADAK_API_BASE 를 .env* 파일에서도 읽지만, option_env! 는 컴파일할 때의 셸 환경 변수만 본다.
    // 서버를 바꿀 때는 .env 파일이 아니라 셸 환경 변수로 넘겨야 두 값이 같다(CI 가 그렇게 한다). 다르면 웹 화면이 막힌다.
    // 빈 값은 config.ts 의 `||` 처럼 기본값으로 본다
    option_env!("VITE_TADAK_API_BASE")
        .filter(|base| !base.is_empty())
        .unwrap_or(DEFAULT_API_BASE)
}

/// 메인 창 빌더에 앱 바탕색·초기화 스크립트·이동 규칙을 붙인다. 플랫폼마다 다른 설정은 부르는 쪽이 더한다.
pub fn with_app_rules<'a, R: Runtime, M: Manager<R>>(
    app: &App<R>,
    builder: WebviewWindowBuilder<'a, R, M>,
) -> WebviewWindowBuilder<'a, R, M> {
    let allowed = allowed_origins(
        api_base(),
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
            Decision::Allow => true,
            Decision::OpenExternal(target) => {
                // 열지 못해도 웹뷰는 지금 페이지에 머문다(막다른 화면이 생기지 않음)
                let _ = handle.opener().open_url(target.as_str(), None::<&str>);
                false
            }
            Decision::Block => false,
        })
}
