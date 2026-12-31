//! 데스크톱(macOS·Windows) 메인 창. 웹 화면도 이 창에서 이동해 열므로(#117, SPEC-desktop-app.md 가정 5) 새 창을 만들지 않고,
//! 뒤로 가는 길을 플랫폼에 맞게 붙인다.
//!
//! - macOS: 트랙패드 스와이프(WKWebView 설정), 메뉴 "이동"의 `⌘[`·`⌘]`. 마우스 뒤로 버튼은 wry 가 이미 처리한다
//! - Windows: `Alt+←`·`Alt+→`·마우스 뒤로 버튼을 WebView2 가 기본으로 처리해 붙일 것이 없다
use crate::main_window::with_app_rules;
use crate::nav_policy::new_window_target;
use std::sync::Arc;
use std::sync::atomic::{AtomicBool, Ordering};
use tauri::webview::NewWindowResponse;
use tauri::{App, WebviewWindow, WebviewWindowBuilder, WindowEvent};
use tauri_plugin_opener::OpenerExt;

/// 데스크톱 main 창을 만든다. 크기·제목은 설정 파일(tauri.conf.json)의 값을 쓰고, 설정의 `"create": false` 가
/// Tauri 가 같은 창을 먼저 만드는 것을 막는다.
pub fn create_main_window(app: &mut App) -> tauri::Result<()> {
    // 설정 파일은 앱에 함께 빌드되므로 창이 없으면 사용자가 고칠 수 없는 빌드 실수다
    let config = app
        .config()
        .app
        .windows
        .first()
        .expect("tauri.conf.json 에 main 창 설정이 없습니다")
        .clone();
    let handle = app.handle().clone();
    let builder = WebviewWindowBuilder::from_config(app, &config)?;
    let window = with_app_rules(app, builder)
        // 초기화 스크립트가 못 잡은 새 창 요청(폼의 target="_blank" 등). 앱 창은 하나라 브라우저로 넘기고 새 창은 만들지 않는다
        .on_new_window(move |url, _features| {
            if let Some(target) = new_window_target(&url) {
                let _ = handle.opener().open_url(target.as_str(), None::<&str>);
            }
            NewWindowResponse::Deny
        })
        // 새 창으로 열던 때처럼 지금 보는 화면(방송 제목 등)을 창 제목에 보인다. 화면을 옮기는 사이의 빈 제목은 건너뛴다
        .on_document_title_changed(|window, title| {
            if !title.is_empty() {
                let _ = window.set_title(&title);
            }
        })
        .build()?;
    #[cfg(target_os = "macos")]
    {
        enable_swipe_back(&window)?;
        crate::leave_confirm::install(&window)?;
        add_history_menu(app)?;
    }
    confirm_close_on_air(&window);
    Ok(())
}

/// 방송 중에 창을 닫으려 하면 페이지의 `confirm()` 으로 확인을 받는다. 창 닫기에는 `beforeunload` 가 오지 않기 때문이다.
/// 방송 중인지는 앱이 페이지에 묻는다(live/new.html 의 `tadakOnAir`). 페이지가 앱을 부르는 길은 열지 않는다.
fn confirm_close_on_air(window: &WebviewWindow) {
    // 고정 문자열이다. "머무르기"라고 분명히 답할 때만 창을 두고, 오류나 다른 화면이면 닫는다
    const ASK: &str = "typeof window.tadakOnAir === 'function' && window.tadakOnAir() \
        && !window.confirm('방송 중이에요. 창을 닫으면 방송이 끝나요. 닫을까요?') ? 'stay' : 'close'";
    let asking = Arc::new(AtomicBool::new(false));
    let target = window.clone();
    window.on_window_event(move |event| {
        let WindowEvent::CloseRequested { api, .. } = event else {
            return;
        };
        // 답을 기다리는 중에 또 닫으려 하면 그냥 닫는다: 페이지가 멈춰 답하지 못해도 창을 닫을 수 있게
        if asking.swap(true, Ordering::SeqCst) {
            return;
        }
        api.prevent_close();
        let (closing, answered) = (target.clone(), asking.clone());
        let asked = target.eval_with_callback(ASK, move |answer| {
            answered.store(false, Ordering::SeqCst);
            if !answer.contains("stay") {
                close_later(closing.clone());
            }
        });
        if asked.is_err() {
            close_later(target.clone());
        }
    });
}

/// 창을 닫는다(다시 묻지 않음). 웹뷰가 답을 전해 주는 도중에 그 웹뷰를 없애지 않도록 다음 차례로 미룬다.
fn close_later(window: WebviewWindow) {
    tauri::async_runtime::spawn(async move {
        let _ = window.destroy();
    });
}

/// 트랙패드 두 손가락 스와이프로 웹뷰 기록을 오간다. WKWebView 기본값은 꺼짐이고 Tauri 설정에 없어 직접 켠다.
#[cfg(target_os = "macos")]
fn enable_swipe_back(window: &tauri::WebviewWindow) -> tauri::Result<()> {
    window.with_webview(|webview| {
        // inner() 는 WKWebView 객체 포인터다. setAllowsBackForwardNavigationGestures: 는 공개 API(macOS 10.10+)
        let wk_webview = webview.inner() as *mut objc2::runtime::AnyObject;
        // SAFETY: with_webview 는 살아 있는 웹뷰를 메인 스레드에서 넘겨준다
        unsafe {
            let _: () = objc2::msg_send![wk_webview, setAllowsBackForwardNavigationGestures: true];
        }
    })
}

/// 메뉴 막대에 "이동"(뒤로 `⌘[`, 앞으로 `⌘]`)을 더한다. WKWebView 는 Safari 와 달리 이 단축키를 스스로 처리하지 않는다.
/// 메뉴를 직접 정하면 Tauri 기본 메뉴(복사·붙여넣기·종료 등)가 사라지므로 기본 메뉴를 만들어 거기에 끼운다.
#[cfg(target_os = "macos")]
fn add_history_menu(app: &App) -> tauri::Result<()> {
    use tauri::Manager;
    use tauri::menu::{Menu, MenuItem, Submenu};

    let back = MenuItem::with_id(app, "history-back", "뒤로", true, Some("Cmd+["))?;
    let forward = MenuItem::with_id(app, "history-forward", "앞으로", true, Some("Cmd+]"))?;
    let history = Submenu::with_items(app, "이동", true, &[&back, &forward])?;
    let menu = Menu::default(app.handle())?;
    // 기본 메뉴 순서는 앱·File·Edit·View·Window·Help. Safari 의 "방문 기록"처럼 View 와 Window 사이에 둔다
    menu.insert(&history, 4)?;
    app.set_menu(menu)?;
    app.on_menu_event(|app, event| {
        // 고정 문자열만 넣는다. history 이동도 이동 규칙(nav_policy)을 그대로 거친다
        let script = match event.id().as_ref() {
            "history-back" => "history.back()",
            "history-forward" => "history.forward()",
            _ => return,
        };
        if let Some(window) = app.get_webview_window("main") {
            let _ = window.eval(script);
        }
    });
    Ok(())
}
