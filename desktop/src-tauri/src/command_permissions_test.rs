//! 실제 설정(tauri.conf.json·capabilities)으로 만든 앱에서 어느 화면이 앱 명령을 부를 수 있는지 확인하는 테스트.
//! 가짜 명령이 진짜(login_state.rs)와 이름이 같아 매크로가 겹치므로 파일을 나눈다.

use tauri::ipc::{CallbackFn, InvokeBody};
use tauri::test::{INVOKE_KEY, get_ipc_response, mock_builder};
use tauri::webview::InvokeRequest;

/// 권한 확인은 명령 이름으로 하므로, 진짜 웹뷰가 필요한 명령 대신 같은 이름의 가짜를 등록한다.
#[tauri::command]
fn check_login() -> bool {
    true
}

/// `label` 창에 뜬 `page` 가 check_login 을 불렀을 때 허용되는가.
fn allowed(app: &tauri::App<tauri::test::MockRuntime>, label: &str, page: &str) -> bool {
    use tauri::Manager;
    let window = app.get_webview_window(label).unwrap_or_else(|| {
        tauri::WebviewWindowBuilder::new(app, label, Default::default())
            .build()
            .unwrap()
    });
    let request = InvokeRequest {
        cmd: "check_login".into(),
        callback: CallbackFn(0),
        error: CallbackFn(1),
        url: page.parse().unwrap(),
        body: InvokeBody::default(),
        headers: Default::default(),
        invoke_key: INVOKE_KEY.to_string(),
    };
    get_ipc_response(&window, request).is_ok()
}

#[test]
fn 앱_로컬_화면만_부를_수_있고_원격_웹_화면은_부를_수_없다() {
    let app = mock_builder()
        .invoke_handler(tauri::generate_handler![check_login])
        .build(tauri::generate_context!("tauri.conf.json", test = true))
        .unwrap();
    // 로컬 화면의 주소는 Windows 만 http://tauri.localhost 다
    let local = if cfg!(windows) {
        "http://tauri.localhost"
    } else {
        "tauri://localhost"
    };
    assert!(allowed(&app, "main", local));
    // main 창이 서버 화면으로 이동해도(모바일, #117) 그 화면에는 권한이 없다
    assert!(!allowed(&app, "main", "https://tadak.zoek.im/account"));
    assert!(!allowed(&app, "web-login", "https://tadak.zoek.im/login"));
}
