//! 타닥 라이브 앱(데스크톱·모바일). 화면 로직은 프런트엔드(TypeScript)에 있고, 여기서는 플러그인을 붙이고
//! 모바일 메인 창을 만든다(이동 규칙, 새 창 요청 우회, iOS 스와이프 뒤로 가기·당겨서 새로 고침, 앱 표시 User-Agent).
//! 스펙: SPEC-mobile-app.md 가정 6·9.
#[cfg(target_os = "ios")]
mod ios_refresh;
mod nav_policy;
mod user_agent;

/// 앱 진입점. 데스크톱은 설정 파일(tauri.conf.json)의 main 창을 쓰고, 모바일은 setup 에서 main 창을 직접 만든다.
#[cfg_attr(mobile, tauri::mobile_entry_point)]
pub fn run() {
    let builder = tauri::Builder::default()
        .plugin(tauri_plugin_os::init())
        .plugin(tauri_plugin_opener::init());
    // 앱 명령은 모바일에만 있다. 부를 수 있는 화면은 capabilities/mobile.json 이 main 창의 앱 로컬 화면으로 좁힌다
    #[cfg(mobile)]
    let builder = builder.invoke_handler(tauri::generate_handler![mobile::set_app_user_agent]);
    builder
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
    use crate::user_agent::{AppPlatform, with_app_marker};
    use tauri::{App, WebviewUrl, WebviewWindowBuilder};
    use tauri_plugin_opener::OpenerExt;

    /// 서버 주소 기본값. 프런트엔드(config.ts)와 같은 값이고, 빌드할 때 VITE_TADAK_API_BASE 로 바꾼다.
    const DEFAULT_API_BASE: &str = "https://tadak.zoek.im";

    /// 앱 배경색(RGB). 웹뷰 바탕과 페이지 바깥(상태 표시줄·홈 바 쪽 띠, 당겼을 때 드러나는 곳)을 이 색으로 칠한다.
    /// 웹 화면의 `--bg`(#16120f)와 같게 유지한다: src/main/resources/static/css/app.css, desktop/src/styles.css
    const APP_BACKGROUND_RGB: (u8, u8, u8) = (0x16, 0x12, 0x0f);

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
            // 웹뷰 바탕색. 상태 표시줄·홈 바 쪽 띠와 당겼을 때 드러나는 영역이 이 색이다. 지정하지 않으면
            // wry 가 시스템 바탕색(다크 모드 검정, 라이트 모드 흰색)을 써서 앱 배경과 다른 띠가 생긴다.
            // 앱 배경(APP_BACKGROUND_RGB)과 같게 맞춘다
            .background_color({
                let (r, g, b) = APP_BACKGROUND_RGB;
                tauri::window::Color(r, g, b, 0xff)
            })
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
        configure_ios_webview(&window)?;
        #[cfg(not(target_os = "ios"))]
        let _ = window; // Android 는 시스템 뒤로 가기가 웹뷰 기록을 되돌린다
        Ok(())
    }

    /// iOS 메인 웹뷰의 제스처를 켠다. Tauri 설정에 두 옵션 모두 없어 WKWebView 에 직접 설정한다.
    /// - 화면 가장자리 스와이프로 웹뷰 기록 되돌리기(WKWebView 기본값은 꺼짐)
    /// - 맨 위에서 당겨서 새로 고침(#109, ios_refresh.rs)
    /// - 페이지 바깥 바탕색과 상태 표시줄 덮개를 앱 배경색으로(#109, cover_status_bar)
    /// - iPhone 가로 모드에서 상태 표시줄 숨기기(#120, use_system_status_bar_rule)
    #[cfg(target_os = "ios")]
    fn configure_ios_webview(window: &tauri::WebviewWindow) -> tauri::Result<()> {
        window.with_webview(|webview| {
            // inner() 는 WKWebView 객체 포인터다. setAllowsBackForwardNavigationGestures: 는 공개 API(iOS 8+)
            let wk_webview = webview.inner() as *mut objc2::runtime::AnyObject;
            unsafe {
                let _: () =
                    objc2::msg_send![wk_webview, setAllowsBackForwardNavigationGestures: true];
                crate::ios_refresh::enable(wk_webview);
                // 페이지 바깥(상태 표시줄·홈 바 쪽 띠, 당겼을 때 드러나는 곳)은 WKWebView 의 underPageBackgroundColor
                // (iOS 15+)로 칠해진다. 창 바탕색(background_color)과는 따로라 wry 가 iOS 에서는 넣지 않으므로
                // 시스템 바탕색(라이트 모드 흰색)이 그대로 띠로 보였다. 앱 배경(APP_BACKGROUND_RGB)으로 맞춘다
                if let Some(color_class) = objc2::runtime::AnyClass::get(c"UIColor") {
                    let (r, g, b) = APP_BACKGROUND_RGB;
                    let bg: objc2::rc::Retained<objc2::runtime::AnyObject> = objc2::msg_send![
                        color_class,
                        colorWithRed: f64::from(r) / 255.0,
                        green: f64::from(g) / 255.0,
                        blue: f64::from(b) / 255.0,
                        alpha: 1.0_f64
                    ];
                    let _: () = objc2::msg_send![wk_webview, setUnderPageBackgroundColor: &*bg];
                    cover_status_bar(wk_webview, &bg);
                }
                // view_controller() 는 웹뷰를 담은 창의 UIViewController(tao 의 TaoUIViewController) 포인터다
                let view_controller = webview.view_controller() as *mut objc2::runtime::AnyObject;
                use_system_status_bar_rule(view_controller);
            }
        })
    }

    /// 상태 표시줄 표시 여부를 UIKit 기본 규칙으로 되돌린다: 세로는 보이고, iPhone 가로(세로 방향이 compact)는 숨긴다(#120).
    ///
    /// tao 의 TaoUIViewController 는 `prefersStatusBarHidden` 을 저장된 값(기본 NO)만 돌려주게 덮어써서
    /// 가로에서도 상태 표시줄이 남았고, 그만큼 safe area 위쪽(62pt)이 빈 띠로 남았다. UIViewController 의 원래 구현은
    /// "세로 방향이 compact 면 YES" 이고, 회전할 때 UIKit 이 이 값을 다시 묻는다.
    /// Info.plist(UIStatusBarHidden)로는 방향별로 나눌 수 없어서, TaoUIViewController 의 구현만 원래 것으로 바꾼다.
    /// 숨기면 safe area 위쪽이 0 이 되어 cover_status_bar 의 판 높이도 저절로 0 이 된다.
    ///
    /// # Safety
    /// `view_controller` 는 살아 있는 UIViewController 이고, 메인 스레드에서 불러야 한다.
    #[cfg(target_os = "ios")]
    unsafe fn use_system_status_bar_rule(view_controller: *mut objc2::runtime::AnyObject) {
        use objc2::runtime::AnyClass;
        let Some(view_controller) = (unsafe { view_controller.as_ref() }) else {
            return;
        };
        let Some(base_class) = AnyClass::get(c"UIViewController") else {
            return;
        };
        let sel = objc2::sel!(prefersStatusBarHidden);
        let (Some(own), Some(base)) = (
            view_controller.class().instance_method(sel),
            base_class.instance_method(sel),
        ) else {
            return;
        };
        // 구현이 같으면 이 컨트롤러는 덮어쓰지 않은 것이다(tao 가 바뀌었거나 이미 되돌림). 이때 own 은
        // UIViewController 의 Method 자체라서 건드리지 않고 끝낸다. 함수 포인터는 == 로 비교하면 경고가 나므로 주소로 비교한다
        if own.implementation() as usize == base.implementation() as usize {
            return;
        }
        // SAFETY: 같은 셀렉터(BOOL 반환, 인자 없음)의 상위 클래스 구현이라 시그니처가 같고, 하위 클래스 인스턴스에서
        // 상위 클래스 구현을 부르는 것은 [super prefersStatusBarHidden] 과 같다. 바뀌는 것은 TaoUIViewController 의 메서드뿐이다
        unsafe {
            own.set_implementation(base.implementation());
            // 이미 화면에 떠 있으므로(가로로 앱을 켠 경우) 새 값을 바로 다시 묻게 한다
            let _: () = objc2::msg_send![view_controller, setNeedsStatusBarAppearanceUpdate];
        }
    }

    /// 상태 표시줄 자리(화면 맨 위 ~ safe area 위끝)를 앱 배경색 판으로 덮는다.
    /// viewport-fit=cover 를 뺀 뒤(#109) 그 자리는 스크롤 뷰 inset 이라 투명해서, 목록을 스크롤하면 내용이
    /// 시계·배터리 뒤로 흐리게 비쳐 지나갔다. 판은 WKWebView 의 맨 앞 자식이라 스크롤과 상관없이 제자리에 있고,
    /// 아래 끝을 safeAreaLayoutGuide 에 묶어 가로 모드·다이내믹 아일랜드 유무에 따라 높이가 저절로 맞춰진다.
    /// 당겨서 새로 고침 스피너는 safe area 아래에 그려지므로(ios_refresh.rs) 이 판에 가리지 않는다.
    ///
    /// # Safety
    /// `wk_webview` 는 살아 있는 WKWebView 이고, 메인 스레드에서 불러야 한다.
    #[cfg(target_os = "ios")]
    unsafe fn cover_status_bar(
        wk_webview: *mut objc2::runtime::AnyObject,
        color: &objc2::runtime::AnyObject,
    ) {
        use objc2::rc::Retained;
        use objc2::runtime::{AnyClass, AnyObject};
        let Some(view_class) = AnyClass::get(c"UIView") else {
            return;
        };
        // SAFETY: 모두 UIView·NSLayoutAnchor 공개 API(iOS 11+)다
        unsafe {
            let cover: Retained<AnyObject> = objc2::msg_send![view_class, new];
            let _: () = objc2::msg_send![&cover, setBackgroundColor: color];
            // 판은 화면 표시만 하고 터치는 받지 않는다(상태 표시줄 탭 = 맨 위로 스크롤이 계속 되게)
            let _: () = objc2::msg_send![&cover, setUserInteractionEnabled: false];
            // 자동 크기(autoresizing) 대신 아래 제약(Auto Layout)으로 위치를 정한다
            let _: () =
                objc2::msg_send![&cover, setTranslatesAutoresizingMaskIntoConstraints: false];
            let _: () = objc2::msg_send![wk_webview, addSubview: &*cover];

            let guide: Retained<AnyObject> = objc2::msg_send![wk_webview, safeAreaLayoutGuide];
            // (판의 앵커, 맞출 앵커) 짝: 위·왼쪽·오른쪽은 웹뷰 끝, 아래는 safe area 위끝
            let pairs: [(Retained<AnyObject>, Retained<AnyObject>); 4] = [
                (
                    objc2::msg_send![&cover, topAnchor],
                    objc2::msg_send![wk_webview, topAnchor],
                ),
                (
                    objc2::msg_send![&cover, leadingAnchor],
                    objc2::msg_send![wk_webview, leadingAnchor],
                ),
                (
                    objc2::msg_send![&cover, trailingAnchor],
                    objc2::msg_send![wk_webview, trailingAnchor],
                ),
                (
                    objc2::msg_send![&cover, bottomAnchor],
                    objc2::msg_send![&guide, topAnchor],
                ),
            ];
            for (own, other) in &pairs {
                let constraint: Retained<AnyObject> =
                    objc2::msg_send![own, constraintEqualToAnchor: &**other];
                let _: () = objc2::msg_send![&constraint, setActive: true];
            }
        }
    }

    /// 웹 화면이 시작할 때 부르는 명령: 웹뷰 기본 UA(`navigator.userAgent`)를 받아 끝에 앱 표시를 붙여 웹뷰에 넣는다.
    /// Tauri 설정의 `userAgent` 는 UA 를 통째로 바꿔 Safari 버전 등 기본 정보가 사라지므로 쓰지 않는다.
    /// 받은 값은 웹 화면이 보낸 것이라 검사한 뒤에만 쓴다(길이·제어문자, user_agent.rs).
    #[tauri::command]
    pub fn set_app_user_agent(
        window: tauri::WebviewWindow,
        base_user_agent: String,
    ) -> Result<(), String> {
        let ua =
            with_app_marker(&base_user_agent, AppPlatform::current()).map_err(|e| e.to_string())?;
        apply_user_agent(&window, ua)
    }

    /// iOS: WKWebView 의 customUserAgent 를 바꾼다. 이후 이 웹뷰의 모든 요청(페이지 이동·fetch) 헤더에 실린다.
    #[cfg(target_os = "ios")]
    fn apply_user_agent(window: &tauri::WebviewWindow, ua: String) -> Result<(), String> {
        window
            .with_webview(move |webview| {
                // inner() 는 WKWebView 객체 포인터다. setCustomUserAgent: 는 공개 API(iOS 9+)이고 NSString 을 받는다
                let wk_webview = webview.inner() as *mut objc2::runtime::AnyObject;
                let ua = objc2_foundation::NSString::from_str(&ua);
                unsafe {
                    let _: () = objc2::msg_send![wk_webview, setCustomUserAgent: &*ua];
                }
            })
            .map_err(|e| e.to_string())
    }

    /// Android: 아직 넣지 않는다(웹뷰 settings.userAgentString 방법은 #99 에서 확인). 적용하지 않았는데 성공을 돌려주면
    /// 서버(#58)가 앱을 브라우저로 보는데도 아무도 모르므로, 실패로 알린다(main.ts 가 경고만 남기고 이동은 계속한다).
    #[cfg(not(target_os = "ios"))]
    fn apply_user_agent(_window: &tauri::WebviewWindow, _ua: String) -> Result<(), String> {
        Err("이 플랫폼은 앱 표시 User-Agent 를 아직 지원하지 않습니다(#99)".to_string())
    }
}
