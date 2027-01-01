//! 앱 플레이어에서 내 다시 보기를 바로 지우는 명령(#202). 로그인 확인(login_state.rs)처럼 웹뷰 쿠키를 여기서 실어 서버에 묻고
//! 화면에는 결과만 준다. 내 영상인지, 지워도 되는지는 서버만 판단한다.
//! 이 명령들을 부를 수 있는 화면은 capabilities 가 main 창의 앱 로컬 화면으로 좁힌다. 원격 웹 화면은 부를 수 없다.

/// 로그인한 회원이 올린 다시 보기면 참. 확인하지 못하면 오류이고, 화면은 삭제 버튼을 숨긴다(recorded-delete.ts).
#[tauri::command]
pub async fn owns_recorded(window: tauri::WebviewWindow, id: u64) -> Result<bool, String> {
    call::owns_recorded(window, id).await
}

/// 다시 보기를 지운다. 이미 지워진 것도 성공이다. 되돌릴 수 없으므로 화면이 먼저 묻고 부른다.
#[tauri::command]
pub async fn delete_recorded(window: tauri::WebviewWindow, id: u64) -> Result<(), String> {
    call::delete_recorded(window, id).await
}

/// Android: 로그인 확인과 같은 이유로 아직 없다(login_state.rs, #99). 오류라서 삭제 버튼이 보이지 않는다.
#[cfg(target_os = "android")]
mod call {
    const UNSUPPORTED: &str = "이 플랫폼은 앱 안 삭제를 아직 지원하지 않습니다(#99)";

    /// 언제나 "지원하지 않음" 오류.
    pub async fn owns_recorded(_window: tauri::WebviewWindow, _id: u64) -> Result<bool, String> {
        Err(UNSUPPORTED.to_string())
    }

    /// 언제나 "지원하지 않음" 오류.
    pub async fn delete_recorded(_window: tauri::WebviewWindow, _id: u64) -> Result<(), String> {
        Err(UNSUPPORTED.to_string())
    }
}

/// 실제 구현(iOS·데스크톱).
#[cfg(not(target_os = "android"))]
mod call {
    use crate::server_call;
    use reqwest::{Method, StatusCode};
    use url::Url;

    /// 서버 응답(RecordedBroadcastApiController.Ownership).
    #[derive(serde::Deserialize)]
    #[serde(rename_all = "camelCase")]
    struct Ownership {
        owned_by_me: bool,
    }

    /// 웹뷰 쿠키로 내 영상인지 묻는다.
    pub async fn owns_recorded(window: tauri::WebviewWindow, id: u64) -> Result<bool, String> {
        let url = server_call::server_url(&format!("/api/broadcasts/{id}/ownership"))?;
        let cookies = server_call::cookies(window, &url).await?;
        ask_ownership(url, &cookies).await
    }

    /// 웹뷰 쿠키로 삭제를 요청한다.
    pub async fn delete_recorded(window: tauri::WebviewWindow, id: u64) -> Result<(), String> {
        let url = server_call::server_url(&format!("/api/broadcasts/{id}"))?;
        let cookies = server_call::cookies(window, &url).await?;
        request_delete(url, &cookies).await
    }

    /// 401(탈퇴·정지된 회원의 남은 세션)은 내 영상이 아니라는 답으로 본다. 그 밖에 200 이 아니면 오류다.
    async fn ask_ownership(url: Url, cookies: &[(String, String)]) -> Result<bool, String> {
        // 보낼 쿠키가 없으면 로그인했을 수 없으니 묻지 않는다
        if cookies.is_empty() {
            return Ok(false);
        }
        let response = server_call::send(Method::GET, url, cookies, None).await?;
        match response.status() {
            StatusCode::OK => {
                let answer: Ownership = response.json().await.map_err(|e| e.to_string())?;
                Ok(answer.owned_by_me)
            }
            StatusCode::UNAUTHORIZED => Ok(false),
            status => Err(format!("서버가 {status} 로 답했습니다")),
        }
    }

    /// 404 는 성공으로 본다: 지웠는데 답만 못 받고 다시 누른 경우이고, 바라던 결과(영상이 없음)와 같다.
    async fn request_delete(url: Url, cookies: &[(String, String)]) -> Result<(), String> {
        let response = server_call::send(Method::DELETE, url, cookies, None).await?;
        match response.status() {
            StatusCode::NO_CONTENT | StatusCode::NOT_FOUND => Ok(()),
            status => Err(format!("서버가 {status} 로 답했습니다")),
        }
    }

    #[cfg(test)]
    mod tests {
        use super::*;
        use crate::server_call::test_server::serve_once;
        use tauri::async_runtime::block_on;

        /// 본문 없는 응답.
        macro_rules! empty {
            ($status:literal) => {
                concat!(
                    "HTTP/1.1 ",
                    $status,
                    "\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
                )
            };
        }

        fn cookies(pairs: &[(&str, &str)]) -> Vec<(String, String)> {
            pairs
                .iter()
                .map(|(name, value)| (name.to_string(), value.to_string()))
                .collect()
        }

        #[test]
        fn 내_영상인지_서버의_답을_돌려준다() {
            let (url, server) = serve_once(
                "/api/broadcasts/7/ownership",
                "HTTP/1.1 200 OK\r\nContent-Length: 18\r\nConnection: close\r\n\r\n{\"ownedByMe\":true}",
            );
            let answer = block_on(ask_ownership(url, &cookies(&[("JSESSIONID", "s1")])));
            assert_eq!(answer, Ok(true));
            let request = server.join().unwrap().to_lowercase();
            assert!(request.starts_with("get /api/broadcasts/7/ownership "));
            assert!(request.contains("cookie: jsessionid=s1\r\n"));
        }

        #[test]
        fn 쿠키가_없거나_로그인이_끝났으면_내_영상이_아니고_없는_영상은_오류다() {
            // 포트 1 에는 서버가 없다: 물었다면 연결 오류가 난다
            let closed = Url::parse("http://127.0.0.1:1/").unwrap();
            assert_eq!(block_on(ask_ownership(closed, &[])), Ok(false));

            let session = cookies(&[("JSESSIONID", "s1")]);
            let (url, _server) = serve_once("/", empty!("401 Unauthorized"));
            assert_eq!(block_on(ask_ownership(url, &session)), Ok(false));
            let (url, _server) = serve_once("/", empty!("404 Not Found"));
            assert!(block_on(ask_ownership(url, &session)).is_err());
        }

        #[test]
        fn 삭제는_웹뷰의_토큰_대신_짝이_맞는_csrf_쿠키와_헤더를_싣는다() {
            let (url, server) = serve_once("/api/broadcasts/7", empty!("204 No Content"));
            let session = cookies(&[("XSRF-TOKEN", "old"), ("JSESSIONID", "s1")]);
            assert_eq!(block_on(request_delete(url, &session)), Ok(()));
            let request = server.join().unwrap().to_lowercase();
            assert!(request.starts_with("delete /api/broadcasts/7 "));
            assert!(request.contains("cookie: jsessionid=s1; xsrf-token=app\r\n"));
            assert!(request.contains("x-xsrf-token: app\r\n"));
        }

        #[test]
        fn 이미_없으면_성공이고_거절과_리다이렉트는_오류다() {
            let delete = |response| {
                let (url, _server) = serve_once("/", response);
                block_on(request_delete(url, &cookies(&[("JSESSIONID", "s1")])))
            };
            assert_eq!(delete(empty!("404 Not Found")), Ok(()));
            assert!(delete(empty!("401 Unauthorized")).is_err());
            assert!(delete(empty!("403 Forbidden")).is_err());
            assert!(delete(empty!("302 Found")).is_err());
        }
    }
}
