//! 로그인 여부 확인(#170). 앱 첫 화면(로컬 출처)은 서버 쿠키를 읽을 수도 실을 수도 없어서, 여기서 웹뷰 쿠키를 꺼내
//! 서버(`GET /api/login-status`)에 묻고 화면에는 참·거짓만 돌려준다.
//!
//! - 쿠키가 있는지로 판단하지 않는다: 로그아웃하거나 세션이 끝나도 JSESSIONID 는 남는다. 서버만 답을 안다.
//! - 쿠키 값은 화면(JavaScript)·오류 문구·로그에 넣지 않고, 설정한 서버로만 보낸다(다른 주소로의 리다이렉트도 따라가지 않는다).
//! - 이 명령을 부를 수 있는 화면은 capabilities 가 main 창의 앱 로컬 화면으로 좁힌다. 원격 웹 화면은 부를 수 없다.
//! - 로그인 유지 쿠키(#172)도 함께 간다. 앱을 껐다 켠 직후에는 세션 쿠키가 사라지고 그 쿠키만 남는다.
//! - 서버가 응답에 새 쿠키(Set-Cookie)를 실어도 웹뷰에 옮기지 않고 버린다. 그래서 서버는 이 API 에서 세션을 만들거나 바꾸지
//!   않고(SecurityConfig), 로그인 유지 토큰도 쓸 때마다 바뀌지 않는다(ADR 0006).

/// 화면이 부르는 명령: 지금 로그인돼 있으면 참. 확인하지 못하면 오류이고, 화면은 로그인하지 않은 것으로 본다(login-state.ts).
#[tauri::command]
pub async fn check_login(window: tauri::WebviewWindow) -> Result<bool, String> {
    check::check_login(window).await
}

/// Android: 아직 넣지 않는다. 웹뷰 쿠키를 읽는 방법과 TLS 라이브러리(native-tls 는 Android 에서 OpenSSL 을 따로 빌드해야 한다)를
/// #99 에서 정한다. 그때까지 머리글은 로그인·회원가입을 보인다.
#[cfg(target_os = "android")]
mod check {
    /// 언제나 "지원하지 않음" 오류.
    pub async fn check_login(_window: tauri::WebviewWindow) -> Result<bool, String> {
        Err("이 플랫폼은 로그인 확인을 아직 지원하지 않습니다(#99)".to_string())
    }
}

/// 쿠키를 읽어 서버에 묻는 실제 구현(iOS·데스크톱).
#[cfg(not(target_os = "android"))]
mod check {
    use crate::server_call;
    use reqwest::{Method, StatusCode};
    use url::Url;

    /// 서버 응답. 필드가 이것 하나다(LoginStatusApiController).
    #[derive(serde::Deserialize)]
    #[serde(rename_all = "camelCase")]
    struct LoginStatus {
        logged_in: bool,
    }

    /// 웹뷰 쿠키로 서버에 로그인 여부를 묻는다.
    pub async fn check_login(window: tauri::WebviewWindow) -> Result<bool, String> {
        let url = server_call::server_url("/api/login-status")?;
        let cookies = server_call::cookies(window, &url).await?;
        ask_server(url, &cookies).await
    }

    /// 서버에 묻는다. 401 은 비로그인이고, 그 밖에 200 이 아니거나 모르는 모양의 응답은 오류다.
    async fn ask_server(url: Url, cookies: &[(String, String)]) -> Result<bool, String> {
        // 보낼 쿠키가 없으면 로그인했을 수 없으니 묻지 않는다(로그인한 적 없는 사용자)
        if cookies.is_empty() {
            return Ok(false);
        }
        let response = server_call::send(Method::GET, url, cookies, None).await?;
        // 탈퇴·이용 정지된 회원의 남은 세션이면 서버가 401 로 답한다(DeletedMemberFilter).
        // 확인에 실패한 것이 아니라 로그인이 끝났다는 답이다
        if response.status() == StatusCode::UNAUTHORIZED {
            return Ok(false);
        }
        if response.status() != StatusCode::OK {
            return Err(format!("서버가 {} 로 답했습니다", response.status()));
        }
        let status: LoginStatus = response.json().await.map_err(|e| e.to_string())?;
        Ok(status.logged_in)
    }

    #[cfg(test)]
    mod tests {
        use super::*;
        use crate::server_call::test_server::serve_once;

        const PATH: &str = "/api/login-status";

        fn ask(url: Url, cookies: &[(&str, &str)]) -> Result<bool, String> {
            let cookies: Vec<_> = cookies
                .iter()
                .map(|(name, value)| (name.to_string(), value.to_string()))
                .collect();
            tauri::async_runtime::block_on(ask_server(url, &cookies))
        }

        #[test]
        fn 쿠키를_모두_실어_묻고_서버의_답을_돌려준다() {
            let (url, server) = serve_once(
                PATH,
                "HTTP/1.1 200 OK\r\nContent-Length: 17\r\nConnection: close\r\n\r\n{\"loggedIn\":true}",
            );
            assert_eq!(
                ask(url, &[("JSESSIONID", "s1"), ("remember-me", "r1")]),
                Ok(true)
            );
            let request = server.join().unwrap().to_lowercase();
            assert!(request.starts_with("get /api/login-status "));
            assert!(request.contains("cookie: jsessionid=s1; remember-me=r1\r\n"));
        }

        #[test]
        fn 쿠키가_있어도_서버가_아니라고_하면_거짓이다() {
            let (url, _server) = serve_once(
                PATH,
                "HTTP/1.1 200 OK\r\nContent-Length: 18\r\nConnection: close\r\n\r\n{\"loggedIn\":false}",
            );
            assert_eq!(ask(url, &[("JSESSIONID", "old")]), Ok(false));
        }

        #[test]
        fn 리다이렉트를_따라가지_않고_오류로_본다() {
            let (url, _server) = serve_once(
                PATH,
                "HTTP/1.1 302 Found\r\nLocation: http://127.0.0.1:1/\r\nContent-Length: 0\r\nConnection: close\r\n\r\n",
            );
            assert!(
                ask(url, &[("JSESSIONID", "s1")])
                    .unwrap_err()
                    .contains("302")
            );
        }

        #[test]
        fn 탈퇴_정지된_회원의_401_은_오류가_아니라_비로그인이다() {
            let (url, _server) = serve_once(
                PATH,
                "HTTP/1.1 401 Unauthorized\r\nContent-Length: 0\r\nConnection: close\r\n\r\n",
            );
            assert_eq!(ask(url, &[("JSESSIONID", "s1")]), Ok(false));
        }

        #[test]
        fn 보낼_쿠키가_없으면_묻지_않고_거짓이다() {
            // 포트 1 에는 서버가 없다: 물었다면 연결 오류가 난다
            let url = Url::parse("http://127.0.0.1:1/api/login-status").unwrap();
            assert_eq!(ask(url, &[]), Ok(false));
        }

        #[test]
        fn 오류_문구에_쿠키_값이_없다() {
            let closed = Url::parse("http://127.0.0.1:1/api/login-status").unwrap();
            let error = ask(closed.clone(), &[("JSESSIONID", "secret")]).unwrap_err();
            assert!(!error.contains("secret"));
            let error = ask(closed, &[("JSESSIONID", "secret\n")]).unwrap_err();
            assert!(!error.contains("secret"));
        }
    }
}
