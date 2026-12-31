//! 로그인 여부 확인(#170). 앱 첫 화면(로컬 출처)은 서버 쿠키를 읽을 수도 실을 수도 없어서, 여기서 웹뷰 쿠키를 꺼내
//! 서버(`GET /api/login-status`)에 묻고 화면에는 참·거짓만 돌려준다.
//!
//! - 쿠키가 있는지로 판단하지 않는다: 로그아웃하거나 세션이 끝나도 JSESSIONID 는 남는다. 서버만 답을 안다.
//! - 쿠키 값은 화면(JavaScript)·오류 문구·로그에 넣지 않고, 설정한 서버로만 보낸다(다른 주소로의 리다이렉트도 따라가지 않는다).
//! - 이 명령을 부를 수 있는 화면은 capabilities 가 main 창의 앱 로컬 화면으로 좁힌다. 원격 웹 화면은 부를 수 없다.
//! - 서버가 응답에 새 쿠키(Set-Cookie)를 실어도 웹뷰에 옮기지 않고 버린다. 지금 이 API 는 쿠키를 바꾸지 않는다.
//!   요청할 때마다 값이 바뀌는 자동 로그인 쿠키(#172)를 쓰게 되면 웹뷰에 옛 값이 남으므로, 그때는 서버가 이 경로에서
//!   쿠키를 바꾸지 않게 하거나 여기서 새 쿠키를 웹뷰에 넣어야 한다.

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
    use reqwest::header::{ACCEPT, COOKIE, HeaderValue};
    use std::time::Duration;
    use url::Url;

    /// 웹뷰가 쿠키를 주기를 기다리는 최대 시간. 보통 몇 ms 다. 다른 플랫폼의 Tauri API 는 시간 제한을 받지 않아 쓰지 않는다.
    #[cfg(any(target_os = "ios", target_os = "macos"))]
    const COOKIE_TIMEOUT: Duration = Duration::from_secs(2);
    /// 서버 답을 기다리는 최대 시간(연결 포함). 화면 쪽 제한(login-state.ts 의 8초)은 이 둘을 더한 것보다 길어야 한다.
    const SERVER_TIMEOUT: Duration = Duration::from_secs(5);

    /// 서버 응답. 필드가 이것 하나다(LoginStatusApiController).
    #[derive(serde::Deserialize)]
    #[serde(rename_all = "camelCase")]
    struct LoginStatus {
        logged_in: bool,
    }

    /// 웹뷰 쿠키로 서버에 로그인 여부를 묻는다.
    pub async fn check_login(window: tauri::WebviewWindow) -> Result<bool, String> {
        let url = Url::parse(crate::server::api_base())
            .and_then(|base| base.join("/api/login-status"))
            .map_err(|e| e.to_string())?;
        let target = url.clone();
        // 쿠키는 메인 스레드의 웹뷰가 준다. 명령을 async 로 두고 별도 스레드에서 기다려야 메인 스레드(화면)가 멈추지 않는다
        let cookies =
            tauri::async_runtime::spawn_blocking(move || webview_cookies(&window, &target))
                .await
                .map_err(|e| e.to_string())??;
        ask_server(url, &cookies).await
    }

    /// 서버에 묻는다. 200 이 아니거나 모르는 모양의 응답은 오류다.
    async fn ask_server(url: Url, cookies: &[(String, String)]) -> Result<bool, String> {
        // 보낼 쿠키가 없으면 로그인했을 수 없으니 묻지 않는다(로그인한 적 없는 사용자)
        if cookies.is_empty() {
            return Ok(false);
        }
        let header = cookies
            .iter()
            .map(|(name, value)| format!("{name}={value}"))
            .collect::<Vec<_>>()
            .join("; ");
        // 오류 문구에 값을 싣지 않는다
        let mut header = HeaderValue::from_str(&header)
            .map_err(|_| "쿠키를 헤더에 넣을 수 없습니다".to_string())?;
        // reqwest·hyper 가 요청을 디버그 출력할 때도 값 대신 Sensitive 로 찍히게 한다
        header.set_sensitive(true);
        let response = reqwest::Client::builder()
            // 다른 주소로 보내는 응답을 따라가면 쿠키가 우리 서버 밖으로 나갈 수 있다
            .redirect(reqwest::redirect::Policy::none())
            .timeout(SERVER_TIMEOUT)
            .build()
            .map_err(|e| e.to_string())?
            .get(url)
            .header(COOKIE, header)
            .header(ACCEPT, "application/json")
            .send()
            .await
            .map_err(|e| e.to_string())?;
        if response.status() != reqwest::StatusCode::OK {
            return Err(format!("서버가 {} 로 답했습니다", response.status()));
        }
        let status: LoginStatus = response.json().await.map_err(|e| e.to_string())?;
        Ok(status.logged_in)
    }

    /// macOS·iOS: WebKit 의 쿠키 저장소를 직접 읽는다. 메인 스레드가 아닌 곳에서 불러야 한다(메인에서 기다리면 멈춘다).
    ///
    /// Tauri 의 `cookies_for_url` 을 쓰지 않는 까닭: wry 0.57.3 은 답을 기다리며 메인 이벤트 루프를 중첩해서 돌리고, iOS 에서는
    /// 이때 tao 0.37.3 이 패닉을 일으켜 앱이 종료된다(#170 실험). macOS 에서는 죽지 않지만 도메인이 글자 그대로 같은지만 보고
    /// 경로는 보지 않아, 두 플랫폼이 같은 길과 같은 규칙(cookie_scope.rs)을 쓰게 한다.
    #[cfg(any(target_os = "ios", target_os = "macos"))]
    fn webview_cookies(
        window: &tauri::WebviewWindow,
        url: &Url,
    ) -> Result<Vec<(String, String)>, String> {
        use crate::cookie_scope::{StoredCookie, cookies_for};
        use objc2::rc::Retained;
        use objc2::runtime::AnyObject;
        use objc2_foundation::{NSArray, NSHTTPCookie};
        use std::ptr::NonNull;

        let (sender, receiver) = std::sync::mpsc::channel::<Vec<StoredCookie>>();
        window
            .with_webview(move |webview| {
                // WebKit 이 쿠키를 다 모으면 메인 스레드에서 부르는 블록. 여기서 Rust 값으로 옮겨 담는다
                let on_cookies =
                    block2::RcBlock::new(move |cookies: NonNull<NSArray<NSHTTPCookie>>| {
                        // SAFETY: WebKit 이 블록이 끝날 때까지 살아 있는 NSArray<NSHTTPCookie> 를 넘긴다
                        let cookies = unsafe { cookies.as_ref() };
                        let stored = cookies
                            .iter()
                            .map(|cookie| StoredCookie {
                                name: cookie.name().to_string(),
                                value: cookie.value().to_string(),
                                domain: cookie.domain().to_string(),
                                path: cookie.path().to_string(),
                                secure: cookie.isSecure(),
                            })
                            .collect();
                        // 기다리던 쪽이 시간 초과로 떠났으면 보낼 곳이 없다. 버리면 된다
                        let _ = sender.send(stored);
                    });
                // inner() 는 WKWebView 객체 포인터다
                let wk_webview = webview.inner() as *mut AnyObject;
                // SAFETY: with_webview 는 메인 스레드에서 불린다. 모두 공개 API(iOS 11+, macOS 10.13+)이고,
                // 블록의 인자 타입이 getAllCookies: 의 완료 처리기와 같다. 블록은 WebKit 이 복사해 붙잡는다
                unsafe {
                    let configuration: Retained<AnyObject> =
                        objc2::msg_send![wk_webview, configuration];
                    let data_store: Retained<AnyObject> =
                        objc2::msg_send![&configuration, websiteDataStore];
                    let cookie_store: Retained<AnyObject> =
                        objc2::msg_send![&data_store, httpCookieStore];
                    let _: () = objc2::msg_send![&cookie_store, getAllCookies: &*on_cookies];
                }
            })
            .map_err(|e| e.to_string())?;
        let cookies = receiver
            .recv_timeout(COOKIE_TIMEOUT)
            .map_err(|_| "웹뷰가 쿠키를 주지 않았습니다".to_string())?;
        Ok(cookies_for(url, cookies))
    }

    /// Windows(WebView2)·Linux: Tauri API 를 쓴다. 주소에 맞는 쿠키를 고르는 일은 웹뷰가 한다.
    /// Windows 에서는 메인 스레드에서 부르면 멈추므로(Tauri 문서) 별도 스레드에서 불러야 한다. 그 API 에는 시간 제한이 없어
    /// 답이 없으면 화면 쪽 제한(login-state.ts)이 끊는다.
    #[cfg(not(any(target_os = "ios", target_os = "macos")))]
    fn webview_cookies(
        window: &tauri::WebviewWindow,
        url: &Url,
    ) -> Result<Vec<(String, String)>, String> {
        let cookies = window
            .cookies_for_url(url.clone())
            .map_err(|e| e.to_string())?;
        Ok(cookies
            .iter()
            .map(|cookie| (cookie.name().to_string(), cookie.value().to_string()))
            .collect())
    }

    #[cfg(test)]
    mod tests {
        use super::*;
        use std::io::{Read, Write};
        use std::net::TcpListener;
        use std::thread::JoinHandle;

        /// 요청 하나를 받아 `response` 로 답하는 서버. 주소와, 받은 요청 글자를 돌려주는 스레드를 준다.
        fn serve_once(response: &'static str) -> (Url, JoinHandle<String>) {
            let listener = TcpListener::bind("127.0.0.1:0").unwrap();
            let port = listener.local_addr().unwrap().port();
            let server = std::thread::spawn(move || {
                let (mut stream, _) = listener.accept().unwrap();
                let mut request = Vec::new();
                let mut chunk = [0; 1024];
                // 본문 없는 GET 이라 빈 줄까지 읽으면 끝이다
                while !request.ends_with(b"\r\n\r\n") {
                    let read = stream.read(&mut chunk).unwrap();
                    assert!(read > 0, "요청이 끝나기 전에 끊겼습니다");
                    request.extend_from_slice(&chunk[..read]);
                }
                stream.write_all(response.as_bytes()).unwrap();
                String::from_utf8(request).unwrap()
            });
            let url = format!("http://127.0.0.1:{port}/api/login-status");
            (Url::parse(&url).unwrap(), server)
        }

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
                "HTTP/1.1 200 OK\r\nContent-Length: 18\r\nConnection: close\r\n\r\n{\"loggedIn\":false}",
            );
            assert_eq!(ask(url, &[("JSESSIONID", "old")]), Ok(false));
        }

        #[test]
        fn 리다이렉트를_따라가지_않고_오류로_본다() {
            let (url, _server) = serve_once(
                "HTTP/1.1 302 Found\r\nLocation: http://127.0.0.1:1/\r\nContent-Length: 0\r\nConnection: close\r\n\r\n",
            );
            assert!(
                ask(url, &[("JSESSIONID", "s1")])
                    .unwrap_err()
                    .contains("302")
            );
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
