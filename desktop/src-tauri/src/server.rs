//! 앱이 붙는 서버의 주소. 이동 규칙(main_window.rs)과 로그인 확인(login_state.rs)이 같은 값을 쓰게 한 곳에 둔다.

/// 서버 주소 기본값. 프런트엔드(config.ts)와 같은 값이고, 빌드할 때 VITE_TADAK_API_BASE 로 바꾼다.
const DEFAULT_API_BASE: &str = "https://tadak.zoek.im";

/// 이 빌드가 쓰는 서버 주소.
///
/// 함정: Vite 는 VITE_TADAK_API_BASE 를 .env* 파일에서도 읽지만, option_env! 는 컴파일할 때의 셸 환경 변수만 본다.
/// 서버를 바꿀 때는 .env 파일이 아니라 셸 환경 변수로 넘겨야 두 값이 같다(CI 가 그렇게 한다). 다르면 웹 화면이 막히고
/// 로그인 여부를 엉뚱한 서버에 묻게 된다.
pub fn api_base() -> &'static str {
    // 빈 값은 config.ts 의 `||` 처럼 기본값으로 본다
    option_env!("VITE_TADAK_API_BASE")
        .filter(|base| !base.is_empty())
        .unwrap_or(DEFAULT_API_BASE)
}
