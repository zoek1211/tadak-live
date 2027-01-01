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

/// 위와 같은 가짜.
#[tauri::command]
fn owns_recorded() -> bool {
    true
}

/// 위와 같은 가짜.
#[tauri::command]
fn delete_recorded() {}

/// 위와 같은 가짜.
#[tauri::command]
fn load_comments() {}

/// 위와 같은 가짜.
#[tauri::command]
fn write_comment() {}

/// 위와 같은 가짜.
#[tauri::command]
fn edit_comment() {}

/// 위와 같은 가짜.
#[tauri::command]
fn delete_comment() {}

/// 위와 같은 가짜.
#[tauri::command]
fn rename_recorded() {}

/// 위와 같은 가짜.
#[tauri::command]
fn report_content() {}

/// 위와 같은 가짜.
#[tauri::command]
fn block_member() {}

/// 앱 로컬 화면만 부를 수 있어야 하는 명령.
const COMMANDS: [&str; 10] = [
    "check_login",
    "owns_recorded",
    "delete_recorded",
    "load_comments",
    "write_comment",
    "edit_comment",
    "delete_comment",
    "rename_recorded",
    "report_content",
    "block_member",
];

/// `label` 창에 뜬 `page` 가 부를 수 있는 명령.
fn allowed(
    app: &tauri::App<tauri::test::MockRuntime>,
    label: &str,
    page: &str,
) -> Vec<&'static str> {
    COMMANDS
        .into_iter()
        .filter(|command| command_allowed(app, label, page, command))
        .collect()
}

/// `label` 창에 뜬 `page` 가 `command` 를 불렀을 때 허용되는가.
fn command_allowed(
    app: &tauri::App<tauri::test::MockRuntime>,
    label: &str,
    page: &str,
    command: &str,
) -> bool {
    use tauri::Manager;
    let window = app.get_webview_window(label).unwrap_or_else(|| {
        tauri::WebviewWindowBuilder::new(app, label, Default::default())
            .build()
            .unwrap()
    });
    let request = InvokeRequest {
        cmd: command.into(),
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
/// 두 파일에 remote 항목이 없는지는 test/capabilities.test.ts 도 본다.
fn app() -> tauri::App<tauri::test::MockRuntime> {
    mock_builder()
        .invoke_handler(tauri::generate_handler![
            check_login,
            owns_recorded,
            delete_recorded,
            load_comments,
            write_comment,
            edit_comment,
            delete_comment,
            rename_recorded,
            report_content,
            block_member
        ])
        .build(tauri::generate_context!("tauri.conf.json", test = true))
        .unwrap()
}

#[test]
fn 데스크톱은_앱_로컬_화면만_부를_수_있고_원격_웹_화면은_부를_수_없다() {
    let app = app();
    assert_eq!(allowed(&app, "main", LOCAL), COMMANDS);
    // 웹 화면도 main 창에서 열리지만(#117) 그 화면에는 권한이 없다
    assert!(allowed(&app, "main", "https://tadak.zoek.im/account").is_empty());
}

/// 모바일 설정도 같은 경계를 지키는지 본다. Tauri 는 빌드 대상의 platforms 로 capability 를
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
    assert!(allowed(&app, "mobile-main", LOCAL).is_empty());

    app.add_capability(serde_json::to_string(mobile).unwrap())
        .unwrap();

    assert_eq!(allowed(&app, "mobile-main", LOCAL), COMMANDS);
    assert!(allowed(&app, "mobile-main", "https://tadak.zoek.im/account").is_empty());
}
