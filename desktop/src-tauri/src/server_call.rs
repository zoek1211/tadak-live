//! 웹뷰의 쿠키를 실어 서버 API 를 부르는 공통 코드(로그인 여부 #170, 내 다시 보기 삭제 #202, 다시 보기의 댓글·신고·차단). Android 에는 아직 없다(#99).
//!
//! 쿠키 값은 화면(JavaScript)·오류 문구·로그에 넣지 않고, 설정한 서버로만 보낸다(다른 주소로의 리다이렉트도 따라가지 않는다).
//! 서버가 응답에 새 쿠키(Set-Cookie)를 실어도 웹뷰에 옮기지 않고 버린다. 그래서 서버는 이 API 들에서 세션을 만들거나 바꾸지
//! 않는다(SecurityConfig.APP_CALLS). 여기서 부를 API 를 늘리면 그 목록에도 넣어야 한다.

use reqwest::header::{ACCEPT, COOKIE, HeaderValue};
use reqwest::{Method, Response};
use std::time::Duration;
use url::Url;

/// 웹뷰가 쿠키를 주기를 기다리는 최대 시간. 보통 몇 ms 다. 다른 플랫폼의 Tauri API 는 시간 제한을 받지 않아 쓰지 않는다.
#[cfg(any(target_os = "ios", target_os = "macos"))]
const COOKIE_TIMEOUT: Duration = Duration::from_secs(2);
/// 서버 답을 기다리는 최대 시간(연결 포함). 화면 쪽 제한(login-state.ts 의 8초)은 이 둘을 더한 것보다 길어야 한다.
const SERVER_TIMEOUT: Duration = Duration::from_secs(5);

/// CSRF 토큰 쿠키 이름(서버의 CookieCsrfTokenRepository).
const CSRF_COOKIE: &str = "XSRF-TOKEN";
/// 변경 요청에 쿠키와 헤더로 똑같이 싣는 값. 비밀이 아니다: 서버는 둘이 같은지만 보고, 막으려는 상대(다른 사이트의 웹 페이지)는
/// 이 헤더를 붙일 수 없다. 웹뷰의 토큰은 앱을 껐다 켜면 사라지므로 기대지 않는다.
const CSRF_VALUE: &str = "app";

/// 설정한 서버의 `path` 주소.
pub fn server_url(path: &str) -> Result<Url, String> {
    Url::parse(crate::server::api_base())
        .and_then(|base| base.join(path))
        .map_err(|e| e.to_string())
}

/// 웹뷰 쿠키 가운데 `url` 에 보낼 것.
pub async fn cookies(
    window: tauri::WebviewWindow,
    url: &Url,
) -> Result<Vec<(String, String)>, String> {
    let target = url.clone();
    // 쿠키는 메인 스레드의 웹뷰가 준다. 명령을 async 로 두고 별도 스레드에서 기다려야 메인 스레드(화면)가 멈추지 않는다
    tauri::async_runtime::spawn_blocking(move || webview_cookies(&window, &target))
        .await
        .map_err(|e| e.to_string())?
}

/// 쿠키를 실어 보내고 응답을 그대로 돌려준다. 상태 코드의 뜻은 부르는 쪽이 정한다. GET 이 아니면 CSRF 토큰도 싣는다.
/// `body` 가 있으면 JSON 으로 보낸다.
pub async fn send(
    method: Method,
    url: Url,
    cookies: &[(String, String)],
    body: Option<&serde_json::Value>,
) -> Result<Response, String> {
    let changes = method != Method::GET;
    let mut pairs: Vec<String> = cookies
        .iter()
        // 웹뷰에 남은 토큰과 함께 보내면 쿠키가 둘이 되어 서버가 어느 쪽을 볼지 알 수 없다
        .filter(|(name, _)| !(changes && name == CSRF_COOKIE))
        .map(|(name, value)| format!("{name}={value}"))
        .collect();
    if changes {
        pairs.push(format!("{CSRF_COOKIE}={CSRF_VALUE}"));
    }
    // 오류 문구에 값을 싣지 않는다
    let mut header = HeaderValue::from_str(&pairs.join("; "))
        .map_err(|_| "쿠키를 헤더에 넣을 수 없습니다".to_string())?;
    // reqwest·hyper 가 요청을 디버그 출력할 때도 값 대신 Sensitive 로 찍히게 한다
    header.set_sensitive(true);
    let mut request = reqwest::Client::builder()
        // 다른 주소로 보내는 응답을 따라가면 쿠키가 우리 서버 밖으로 나갈 수 있다
        .redirect(reqwest::redirect::Policy::none())
        .timeout(SERVER_TIMEOUT)
        .build()
        .map_err(|e| e.to_string())?
        .request(method, url)
        .header(COOKIE, header)
        .header(ACCEPT, "application/json");
    if changes {
        request = request.header("X-XSRF-TOKEN", CSRF_VALUE);
    }
    if let Some(body) = body {
        request = request.json(body);
    }
    request.send().await.map_err(|e| e.to_string())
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
            // SAFETY: inner() 는 WKWebView 객체 포인터이고, with_webview 는 메인 스레드에서 불린다. 블록의 인자 타입이
            // getAllCookies: 의 완료 처리기와 같고, 블록은 WebKit 이 복사해 붙잡는다
            unsafe {
                // 저장소가 없으면 그냥 돌아간다. 블록과 함께 sender 가 버려져 기다리는 쪽이 바로 오류를 받는다
                let Some(cookie_store) = http_cookie_store(webview.inner().cast()) else {
                    return;
                };
                let _: () = objc2::msg_send![&cookie_store, getAllCookies: &*on_cookies];
            }
        })
        .map_err(|e| e.to_string())?;
    let cookies = receiver
        .recv_timeout(COOKIE_TIMEOUT)
        .map_err(|_| "웹뷰가 쿠키를 주지 않았습니다".to_string())?;
    Ok(cookies_for(url, cookies))
}

/// 웹뷰의 쿠키 저장소(WKHTTPCookieStore). 중간 객체 가운데 하나라도 nil 이면 None.
///
/// 보통 nil 이 아니지만 `Retained` 로 바로 받으면 nil 일 때 패닉하고, 메인 스레드의 네이티브 콜백 안이라 앱이 종료된다.
/// 로그인 확인은 실패해도 되는 기능이라 앱까지 끝내지 않는다.
///
/// # Safety
/// `wk_webview` 는 null 이거나 살아 있는 WKWebView 이고, 메인 스레드에서 불러야 한다.
#[cfg(any(target_os = "ios", target_os = "macos"))]
unsafe fn http_cookie_store(
    wk_webview: *mut objc2::runtime::AnyObject,
) -> Option<objc2::rc::Retained<objc2::runtime::AnyObject>> {
    use objc2::rc::Retained;
    use objc2::runtime::AnyObject;
    // SAFETY: 모두 객체를 돌려주는 공개 API(iOS 11+, macOS 10.13+)다
    unsafe {
        let webview = wk_webview.as_ref()?;
        let configuration: Option<Retained<AnyObject>> = objc2::msg_send![webview, configuration];
        let data_store: Option<Retained<AnyObject>> =
            objc2::msg_send![&configuration?, websiteDataStore];
        objc2::msg_send![&data_store?, httpCookieStore]
    }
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

/// 이 코드를 쓰는 모듈의 테스트가 함께 쓰는 가짜 서버.
#[cfg(test)]
pub mod test_server {
    use std::io::{Read, Write};
    use std::net::TcpListener;
    use std::thread::JoinHandle;
    use url::Url;

    /// 빈 줄까지 왔고, Content-Length 만큼의 본문도 다 왔는가.
    fn complete(request: &[u8]) -> bool {
        let text = String::from_utf8_lossy(request).to_lowercase();
        let Some((head, _)) = text.split_once("\r\n\r\n") else {
            return false;
        };
        let length = head
            .lines()
            .find_map(|line| line.strip_prefix("content-length: "))
            .map_or(0, |value| value.trim().parse().unwrap());
        // 머리는 ASCII 라 소문자로 바꿔도 길이가 같다
        request.len() >= head.len() + 4 + length
    }

    /// 요청 하나를 받아 `response` 로 답하는 서버. 주소와, 받은 요청 글자를 돌려주는 스레드를 준다.
    pub fn serve_once(path: &str, response: &'static str) -> (Url, JoinHandle<String>) {
        let listener = TcpListener::bind("127.0.0.1:0").unwrap();
        let port = listener.local_addr().unwrap().port();
        let server = std::thread::spawn(move || {
            let (mut stream, _) = listener.accept().unwrap();
            let mut request = Vec::new();
            let mut chunk = [0; 1024];
            while !complete(&request) {
                let read = stream.read(&mut chunk).unwrap();
                assert!(read > 0, "요청이 끝나기 전에 끊겼습니다");
                request.extend_from_slice(&chunk[..read]);
            }
            stream.write_all(response.as_bytes()).unwrap();
            String::from_utf8(request).unwrap()
        });
        let url = format!("http://127.0.0.1:{port}{path}");
        (Url::parse(&url).unwrap(), server)
    }
}

#[cfg(all(test, target_os = "macos"))]
mod tests {
    use super::*;

    /// 물어보면 언제나 nil 을 돌려주는 가짜 WebKit 객체로, 어느 단계가 nil 이어도 패닉 없이 None 인지 본다.
    #[test]
    fn webkit_객체가_nil_이어도_죽지_않는다() {
        use objc2::rc::Retained;
        use objc2::runtime::{AnyClass, AnyObject, ClassBuilder, NSObject, Sel};
        use objc2::{ClassType, msg_send, sel};

        /// 모든 셀렉터의 답: nil
        extern "C-unwind" fn nil(_: &AnyObject, _: Sel) -> *mut AnyObject {
            std::ptr::null_mut()
        }
        /// configuration 만 자기 자신을 돌려줘 다음 단계(websiteDataStore)가 nil 인 경우를 만든다
        extern "C-unwind" fn itself(this: &AnyObject, _: Sel) -> *mut AnyObject {
            std::ptr::from_ref(this).cast_mut()
        }
        /// `configuration` 구현만 다른 가짜 클래스를 만들어 객체 하나를 돌려준다.
        fn fake(
            name: &std::ffi::CStr,
            configuration: extern "C-unwind" fn(&AnyObject, Sel) -> *mut AnyObject,
        ) -> Retained<AnyObject> {
            let mut builder = ClassBuilder::new(name, NSObject::class()).unwrap();
            // SAFETY: 두 메서드 모두 인자 없이 객체를 돌려주는 시그니처다
            unsafe {
                builder.add_method(
                    sel!(configuration),
                    configuration as extern "C-unwind" fn(_, _) -> _,
                );
                builder.add_method(
                    sel!(websiteDataStore),
                    nil as extern "C-unwind" fn(_, _) -> _,
                );
            }
            let class: &AnyClass = builder.register();
            // SAFETY: NSObject 하위 클래스라 new 로 만들 수 있다
            unsafe { msg_send![class, new] }
        }

        let no_configuration = fake(c"TadakFakeNoConfiguration", nil);
        let no_data_store = fake(c"TadakFakeNoDataStore", itself);
        // SAFETY: null 이거나 살아 있는 객체다
        unsafe {
            assert!(http_cookie_store(std::ptr::null_mut()).is_none());
            assert!(http_cookie_store(Retained::as_ptr(&no_configuration).cast_mut()).is_none());
            assert!(http_cookie_store(Retained::as_ptr(&no_data_store).cast_mut()).is_none());
        }
    }
}
