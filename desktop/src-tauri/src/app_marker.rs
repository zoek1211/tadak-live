//! 앱 표시 User-Agent 를 웹뷰에 넣는 명령(#110, 데스크톱은 #117). 표시 문자열을 만들고 검사하는 일은 user_agent.rs 가 한다.
use crate::user_agent::{AppPlatform, with_app_marker};

/// 앱 화면이 시작할 때 부르는 명령: 웹뷰 기본 UA(`navigator.userAgent`)를 받아 끝에 앱 표시를 붙여 웹뷰에 넣는다.
/// Tauri 설정의 `userAgent` 는 UA 를 통째로 바꿔 Safari 버전 등 기본 정보가 사라지므로 쓰지 않는다.
/// 받은 값은 웹 화면이 보낸 것이라 검사한 뒤에만 쓴다(길이·제어문자, user_agent.rs).
#[tauri::command]
pub fn set_app_user_agent(
    window: tauri::WebviewWindow,
    base_user_agent: String,
) -> Result<(), String> {
    let platform = AppPlatform::current().ok_or("이 플랫폼은 앱 표시가 없습니다")?;
    let ua = with_app_marker(&base_user_agent, platform).map_err(|e| e.to_string())?;
    apply_user_agent(&window, ua)
}

/// macOS·iOS: WKWebView 의 customUserAgent 를 바꾼다. 이후 이 웹뷰의 모든 요청(페이지 이동·fetch) 헤더에 실린다.
#[cfg(any(target_os = "macos", target_os = "ios"))]
fn apply_user_agent(window: &tauri::WebviewWindow, ua: String) -> Result<(), String> {
    window
        .with_webview(move |webview| {
            // inner() 는 WKWebView 객체 포인터다. setCustomUserAgent: 는 공개 API(macOS 10.11+, iOS 9+)이고 NSString 을 받는다
            let wk_webview = webview.inner() as *mut objc2::runtime::AnyObject;
            let ua = objc2_foundation::NSString::from_str(&ua);
            // SAFETY: with_webview 는 살아 있는 웹뷰를 메인 스레드에서 넘겨준다
            unsafe {
                let _: () = objc2::msg_send![wk_webview, setCustomUserAgent: &*ua];
            }
        })
        .map_err(|e| e.to_string())
}

/// Windows: WebView2 설정의 UserAgent 를 바꾼다. 다음 페이지 이동부터 요청 헤더에 실린다.
#[cfg(windows)]
fn apply_user_agent(window: &tauri::WebviewWindow, ua: String) -> Result<(), String> {
    use webview2_com::Microsoft::Web::WebView2::Win32::ICoreWebView2Settings2;
    use windows::core::{HSTRING, Interface};

    // 결과를 받아 와 실패를 앱 화면에 알린다: 조용히 넘기면 서버가 앱을 브라우저로 보는 이유를 알 수 없다
    let (sender, receiver) = std::sync::mpsc::channel();
    window
        .with_webview(move |webview| {
            // UserAgent 는 설정의 두 번째 판(Settings2)부터 있다. WebView2 런타임이 스스로 갱신돼 보통은 늘 있다
            // SAFETY: with_webview 는 살아 있는 웹뷰를 메인(UI) 스레드에서 넘겨주고, COM 호출은 그 스레드에서 해야 한다
            let result = unsafe {
                webview
                    .controller()
                    .CoreWebView2()
                    .and_then(|core| core.Settings())
                    .and_then(|settings| settings.cast::<ICoreWebView2Settings2>())
                    .and_then(|settings| settings.SetUserAgent(&HSTRING::from(ua.as_str())))
            };
            let _ = sender.send(result.map_err(|e| e.to_string()));
        })
        .map_err(|e| e.to_string())?;
    receiver.recv().map_err(|e| e.to_string())?
}

/// Android: 아직 넣지 않는다(웹뷰 settings.userAgentString 방법은 #99 에서 확인). 적용하지 않았는데 성공을 돌려주면
/// 서버(#58)가 앱을 브라우저로 보는데도 아무도 모르므로, 실패로 알린다(main.ts 가 경고만 남기고 이동은 계속한다).
#[cfg(not(any(target_os = "macos", target_os = "ios", windows)))]
fn apply_user_agent(_window: &tauri::WebviewWindow, _ua: String) -> Result<(), String> {
    Err("이 플랫폼은 앱 표시 User-Agent 를 아직 지원하지 않습니다(#99)".to_string())
}
