//! 타닥 라이브 앱(데스크톱·모바일). 화면 로직은 프런트엔드(TypeScript)에 있고, 여기서는 플러그인을 붙이고
//! 모바일 메인 창을 만든다(이동 규칙, 새 창 요청 우회, iOS 스와이프 뒤로 가기). 스펙: SPEC-mobile-app.md 가정 6.
mod nav_policy;

/// 앱 진입점. 데스크톱은 설정 파일(tauri.conf.json)의 main 창을 쓰고, 모바일은 setup 에서 main 창을 직접 만든다.
#[cfg_attr(mobile, tauri::mobile_entry_point)]
pub fn run() {
    tauri::Builder::default()
        .plugin(tauri_plugin_os::init())
        .plugin(tauri_plugin_opener::init())
        .setup(|app| {
            #[cfg(mobile)]
            mobile::create_main_window(app)?;
            #[cfg(not(mobile))]
            let _ = app; // 데스크톱은 설정 파일의 창을 그대로 쓴다
            Ok(())
        })
        .run(tauri::generate_context!())
        .expect("타닥 라이브 앱을 시작하지 못했습니다");
}

#[cfg(mobile)]
mod mobile {
    use crate::nav_policy::{Decision, Origin, decide};
    use tauri::{App, WebviewUrl, WebviewWindowBuilder};
    use tauri_plugin_opener::OpenerExt;

    /// 서버 주소 기본값. 프런트엔드(config.ts)와 같은 값이고, 빌드할 때 VITE_TADAK_API_BASE 로 바꾼다.
    const DEFAULT_API_BASE: &str = "https://tadak.zoek.im";

    /// 앱 로컬 화면의 출처. iOS 는 tauri://localhost, Android 는 http(s)://tauri.localhost.
    const LOCAL_ORIGINS: [&str; 3] = [
        "tauri://localhost",
        "http://tauri.localhost",
        "https://tauri.localhost",
    ];

    /// 웹뷰 안에서 이동해도 되는 출처: 서버, 앱 로컬 화면, 그리고 디버그 빌드에서만 개발 서버.
    fn allowed_origins(app: &App) -> Vec<Origin> {
        // 함정: Vite 는 VITE_TADAK_API_BASE 를 .env* 파일에서도 읽지만, option_env! 는 컴파일할 때의 셸 환경 변수만 본다.
        // 서버를 바꿀 때는 .env 파일이 아니라 셸 환경 변수로 넘겨야 두 값이 같다(CI 가 그렇게 한다). 다르면 웹 화면이 막힌다.
        // 빈 값은 config.ts 의 `||` 처럼 기본값으로 본다
        let api_base = option_env!("VITE_TADAK_API_BASE")
            .filter(|base| !base.is_empty())
            .unwrap_or(DEFAULT_API_BASE);
        // 릴리스 빌드에서는 아래 개발 서버 줄이 빠져 mut 가 필요 없다
        #[cfg_attr(not(debug_assertions), allow(unused_mut))]
        let mut origins: Vec<Origin> = std::iter::once(api_base)
            .chain(LOCAL_ORIGINS)
            .filter_map(Origin::parse)
            .collect();
        // 개발 서버(pnpm tauri ios dev 는 기기에서 닿는 Mac 주소로 바꿔 넣는다)는 릴리스 빌드에 넣지 않는다
        #[cfg(debug_assertions)]
        if let Some(dev_url) = &app.config().build.dev_url {
            origins.push(Origin::of(dev_url));
        }
        #[cfg(not(debug_assertions))]
        let _ = app;
        origins
    }

    /// 모바일 main 창. 설정 파일에서는 만들지 않는다(tauri.ios/android.conf.json 의 "windows": []).
    /// 레이블은 capabilities/mobile.json 이 가리키는 "main" 이어야 앱 화면에 권한이 붙는다.
    pub fn create_main_window(app: &mut App) -> tauri::Result<()> {
        let allowed = allowed_origins(app);
        let handle = app.handle().clone();
        let window = WebviewWindowBuilder::new(app, "main", WebviewUrl::default())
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
            .build()?;
        #[cfg(target_os = "ios")]
        enable_swipe_back(&window)?;
        #[cfg(not(target_os = "ios"))]
        let _ = window; // Android 는 시스템 뒤로 가기가 웹뷰 기록을 되돌린다
        Ok(())
    }

    /// iOS 화면 가장자리 스와이프로 웹뷰 기록을 되돌린다. WKWebView 기본값은 꺼짐이고 Tauri 설정에 이 옵션이 없어 직접 켠다.
    #[cfg(target_os = "ios")]
    fn enable_swipe_back(window: &tauri::WebviewWindow) -> tauri::Result<()> {
        window.with_webview(|webview| {
            // inner() 는 WKWebView 객체 포인터다. setAllowsBackForwardNavigationGestures: 는 공개 API(iOS 8+)
            let wk_webview = webview.inner() as *mut objc2::runtime::AnyObject;
            unsafe {
                let _: () =
                    objc2::msg_send![wk_webview, setAllowsBackForwardNavigationGestures: true];
            }
        })
    }
}
