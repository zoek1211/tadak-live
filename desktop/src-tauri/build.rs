//! 빌드 스크립트. 앱이 정의한 명령을 등록해 권한 이름(`allow-set-app-user-agent` 등)을 만든다.
//! 등록한 명령은 capability 가 허용해야만 불린다(capabilities/default.json·mobile.json).
fn main() {
    tauri_build::try_build(tauri_build::Attributes::new().app_manifest(
        tauri_build::AppManifest::new().commands(&[
            "set_app_user_agent",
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
        ]),
    ))
    .expect("tauri 빌드 설정을 만들지 못했습니다");
}
