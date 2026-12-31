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

/// 로컬 화면의 주소. Windows 만 http://tauri.localhost 다.
const LOCAL: &str = if cfg!(windows) {
    "http://tauri.localhost"
} else {
    "tauri://localhost"
};

/// 이 저장소의 설정으로 만든 가짜 앱. 데스크톱 빌드라 capabilities 가운데 default.json 만 적용돼 있다.
fn app() -> tauri::App<tauri::test::MockRuntime> {
    mock_builder()
        .invoke_handler(tauri::generate_handler![check_login])
        .build(tauri::generate_context!("tauri.conf.json", test = true))
        .unwrap()
}

#[test]
fn 데스크톱은_앱_로컬_화면만_부를_수_있고_원격_웹_화면은_부를_수_없다() {
    let app = app();
    assert!(allowed(&app, "main", LOCAL));
    // main 창이 서버 화면으로 이동해도(#117) 그 화면에는 권한이 없다
    assert!(!allowed(&app, "main", "https://tadak.zoek.im/account"));
    assert!(!allowed(&app, "web-login", "https://tadak.zoek.im/login"));
}

/// 모바일은 main 창이 실제로 서버 화면으로 이동하므로 이 경계가 가장 중요하다. Tauri 는 빌드 대상의 platforms 로 capability 를
/// 거르고 CI 는 macOS 에서만 이 테스트를 돌리므로, mobile.json 의 platforms 를 떼고 가짜 앱에 직접 더해 확인한다.
#[test]
fn 모바일도_앱_로컬_화면만_부를_수_있고_원격_웹_화면은_부를_수_없다() {
    use tauri::Manager;
    let mut mobile: serde_json::Value =
        serde_json::from_str(include_str!("../capabilities/mobile.json")).unwrap();
    let mobile = mobile.as_object_mut().unwrap();
    mobile.remove("platforms");
    // default.json 이 이미 main 에 권한을 주므로, 모바일 설정만의 효과를 보려고 창 이름을 바꿔 붙인다
    assert_eq!(mobile["windows"], serde_json::json!(["main"]));
    mobile.insert("windows".into(), serde_json::json!(["mobile-main"]));
    let app = app();
    assert!(!allowed(&app, "mobile-main", LOCAL));

    app.add_capability(serde_json::to_string(mobile).unwrap())
        .unwrap();

    assert!(allowed(&app, "mobile-main", LOCAL));
    assert!(!allowed(
        &app,
        "mobile-main",
        "https://tadak.zoek.im/account"
    ));
    assert!(!allowed(&app, "web-login", "https://tadak.zoek.im/login"));
}

/// 위 테스트는 주소 몇 개만 보므로, 어떤 원격 출처도 열려 있지 않은지는 설정 파일에서 바로 확인한다.
#[test]
fn 어느_capability_에도_원격_출처가_없다() {
    for file in [
        include_str!("../capabilities/default.json"),
        include_str!("../capabilities/mobile.json"),
    ] {
        let capability: serde_json::Value = serde_json::from_str(file).unwrap();
        assert!(capability.get("remote").is_none());
        assert_eq!(capability["windows"], serde_json::json!(["main"]));
    }
}
