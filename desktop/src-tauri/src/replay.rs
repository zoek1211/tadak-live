//! 앱의 다시 보기 화면이 쓰는 명령: 댓글 읽기·쓰기, 제목 수정, 신고, 차단. 계약은 SPEC-broadcast-api.md.
//! recorded_delete.rs 처럼 웹뷰 쿠키를 여기서 실어 부르고 화면에는 결과만 준다. 규칙과 권한은 서버가 검사한다.
//! 명령마다 정해진 주소만 부른다: 아무 주소나 받는 명령 하나로 만들면 화면이 로그인된 채로 서버의 모든 API 를 부를 수 있게 된다.

use serde_json::{Value, json};

/// 화면이 안내를 고르는 데 쓰는 실패. `message` 는 `rejected` 일 때만 회원에게 그대로 보일 서버의 이유다.
#[derive(Debug, PartialEq, serde::Serialize)]
pub struct CallError {
    kind: ErrorKind,
    message: String,
}

/// 실패의 종류.
#[derive(Debug, PartialEq, Clone, Copy, serde::Serialize)]
#[serde(rename_all = "lowercase")]
#[cfg_attr(target_os = "android", allow(dead_code))]
enum ErrorKind {
    /// 규칙 위반(400).
    Rejected,
    /// 로그인이 필요함(401).
    Login,
    /// 내 것이 아님(403).
    Forbidden,
    /// 이미 지워졌거나 없음(404).
    Gone,
    /// 그 밖: 서버에 닿지 않음, 서버 오류 등. 변경 요청이면 처리됐는지 알 수 없다.
    Failed,
}

/// 댓글 목록과 로그인 여부(서버의 CommentApiController.Page. 로그인 쿠키를 못 읽었으면 loggedIn 만 null). 모양은 화면(replay-api.ts)이 확인한다.
#[tauri::command]
pub async fn load_comments(window: tauri::WebviewWindow, id: u64) -> Result<Value, CallError> {
    call::get_public(window, &format!("/api/broadcasts/{id}/comments")).await
}

/// 다시 보기에 댓글을 단다.
#[tauri::command]
pub async fn write_comment(
    window: tauri::WebviewWindow,
    id: u64,
    body: String,
) -> Result<Value, CallError> {
    let path = format!("/api/broadcasts/{id}/comments");
    call::change(window, "POST", &path, Some(json!({ "body": body }))).await
}

/// 내 댓글을 고친다.
#[tauri::command]
pub async fn edit_comment(
    window: tauri::WebviewWindow,
    id: u64,
    body: String,
) -> Result<Value, CallError> {
    let path = format!("/api/comments/{id}");
    call::change(window, "PATCH", &path, Some(json!({ "body": body }))).await
}

/// 내 댓글을 지운다. 되돌릴 수 없으므로 화면이 먼저 묻고 부른다.
#[tauri::command]
pub async fn delete_comment(window: tauri::WebviewWindow, id: u64) -> Result<Value, CallError> {
    call::change(window, "DELETE", &format!("/api/comments/{id}"), None).await
}

/// 내 다시 보기의 제목을 고치고, 서버가 저장한 제목(`{"title"}`)을 돌려준다.
#[tauri::command]
pub async fn rename_recorded(
    window: tauri::WebviewWindow,
    id: u64,
    title: String,
) -> Result<Value, CallError> {
    let path = format!("/api/broadcasts/{id}");
    call::change(window, "PATCH", &path, Some(json!({ "title": title }))).await
}

/// 방송·댓글·회원을 신고한다. `target` 은 서버의 ReportRequestType 이름이다.
#[tauri::command]
pub async fn report_content(
    window: tauri::WebviewWindow,
    target: String,
    id: u64,
    reason: String,
    description: String,
) -> Result<Value, CallError> {
    let body = json!({ "type": target, "id": id, "reason": reason, "description": description });
    call::change(window, "POST", "/api/reports", Some(body)).await
}

/// 댓글·방송의 주인을 차단한다. `target` 은 report_content 와 같다.
#[tauri::command]
pub async fn block_member(
    window: tauri::WebviewWindow,
    target: String,
    id: u64,
) -> Result<Value, CallError> {
    let body = json!({ "type": target, "id": id });
    call::change(window, "POST", "/api/blocks", Some(body)).await
}

/// Android: 웹뷰 쿠키를 읽는 길이 아직 없다(login_state.rs, #99). 화면은 이 명령 대신 웹 화면을 연다(main.ts).
#[cfg(target_os = "android")]
mod call {
    use super::{CallError, ErrorKind, Value};

    fn unsupported() -> CallError {
        CallError {
            kind: ErrorKind::Failed,
            message: "이 플랫폼은 아직 지원하지 않습니다(#99)".into(),
        }
    }

    /// 언제나 "지원하지 않음" 오류.
    pub async fn get_public(_: tauri::WebviewWindow, _: &str) -> Result<Value, CallError> {
        Err(unsupported())
    }

    /// 언제나 "지원하지 않음" 오류.
    pub async fn change(
        _: tauri::WebviewWindow,
        _: &str,
        _: &str,
        _: Option<Value>,
    ) -> Result<Value, CallError> {
        Err(unsupported())
    }
}

/// 실제 구현(iOS·데스크톱).
#[cfg(not(target_os = "android"))]
mod call {
    use super::{CallError, ErrorKind, Value};
    use crate::server_call;
    use reqwest::{Method, Response, StatusCode};
    use url::Url;

    type Cookies = [(String, String)];

    /// 누구나 읽는 것을 읽는다.
    pub async fn get_public(window: tauri::WebviewWindow, path: &str) -> Result<Value, CallError> {
        let url = server_call::server_url(path).map_err(failed)?;
        match server_call::cookies(window, &url).await {
            Ok(cookies) => read(url, &cookies).await,
            // 쿠키를 못 읽어도 누구나 보는 것은 보인다
            Err(_) => read(url, &[]).await.map(login_unknown),
        }
    }

    /// 쿠키 없이 물은 답의 `loggedIn: false` 는 "비로그인"이 아니라 "모름"이다. 화면이 둘을 구분하게 null 로 바꾼다.
    fn login_unknown(mut answer: Value) -> Value {
        if let Some(logged_in) = answer.get_mut("loggedIn") {
            *logged_in = Value::Null;
        }
        answer
    }

    /// 로그인한 회원으로 서버의 것을 바꾼다.
    pub async fn change(
        window: tauri::WebviewWindow,
        method: &str,
        path: &str,
        body: Option<Value>,
    ) -> Result<Value, CallError> {
        let method = Method::from_bytes(method.as_bytes()).map_err(|e| failed(e.to_string()))?;
        let url = server_call::server_url(path).map_err(failed)?;
        let cookies = server_call::cookies(window, &url).await.map_err(failed)?;
        request(method, url, &cookies, body).await
    }

    /// 탈퇴·정지된 회원의 남은 세션은 읽기에도 401 이다. 그때는 비로그인으로 다시 읽는다.
    async fn read(url: Url, cookies: &Cookies) -> Result<Value, CallError> {
        match request(Method::GET, url.clone(), cookies, None).await {
            Err(e) if e.kind == ErrorKind::Login && !cookies.is_empty() => {
                request(Method::GET, url, &[], None).await
            }
            answer => answer,
        }
    }

    async fn request(
        method: Method,
        url: Url,
        cookies: &Cookies,
        body: Option<Value>,
    ) -> Result<Value, CallError> {
        let response = server_call::send(method, url, cookies, body.as_ref())
            .await
            .map_err(failed)?;
        answer(response).await
    }

    /// 상태 코드를 화면이 쓰는 결과로 바꾼다. 본문 없는 성공(204)은 null 이다.
    async fn answer(response: Response) -> Result<Value, CallError> {
        let kind = match response.status() {
            StatusCode::NO_CONTENT => return Ok(Value::Null),
            StatusCode::OK => return response.json().await.map_err(|e| failed(e.to_string())),
            StatusCode::BAD_REQUEST => {
                // 이유가 없는 400(요청 모양이 틀림)은 회원에게 보일 말이 없다
                let problem: Value = response.json().await.unwrap_or_default();
                return Err(match problem["detail"].as_str() {
                    Some(detail) => CallError {
                        kind: ErrorKind::Rejected,
                        message: detail.to_string(),
                    },
                    None => failed("서버가 이유 없이 400 으로 답했습니다".into()),
                });
            }
            StatusCode::UNAUTHORIZED => ErrorKind::Login,
            StatusCode::FORBIDDEN => ErrorKind::Forbidden,
            StatusCode::NOT_FOUND => ErrorKind::Gone,
            _ => ErrorKind::Failed,
        };
        Err(CallError {
            kind,
            message: format!("서버가 {} 로 답했습니다", response.status()),
        })
    }

    fn failed(message: String) -> CallError {
        CallError {
            kind: ErrorKind::Failed,
            message,
        }
    }

    #[cfg(test)]
    mod tests {
        use super::*;
        use crate::server_call::test_server::serve_once;
        use serde_json::json;
        use tauri::async_runtime::block_on;

        /// 본문 있는 응답. 가짜 서버가 `'static` 글자를 받으므로 테스트 동안만 남겨 둔다.
        fn response(status: &str, body: &str) -> &'static str {
            let length = body.len();
            format!("HTTP/1.1 {status}\r\nContent-Type: application/json\r\nContent-Length: {length}\r\nConnection: close\r\n\r\n{body}").leak()
        }

        fn session() -> Vec<(String, String)> {
            vec![("JSESSIONID".into(), "s1".into())]
        }

        #[test]
        fn 변경은_본문을_json_으로_싣고_csrf_짝을_맞춘다() {
            let (url, server) = serve_once("/api/comments/3", response("204 No Content", ""));
            let body = Some(json!({ "body": "hi" }));
            let answer = block_on(request(Method::PATCH, url, &session(), body));
            assert_eq!(answer, Ok(Value::Null));
            let sent = server.join().unwrap().to_lowercase();
            assert!(sent.starts_with("patch /api/comments/3 "));
            assert!(sent.contains("content-type: application/json\r\n"));
            assert!(sent.contains("cookie: jsessionid=s1; xsrf-token=app\r\n"));
            assert!(sent.contains("x-xsrf-token: app\r\n"));
        }

        #[test]
        fn 성공한_답의_본문을_그대로_돌려준다() {
            let (url, _server) = serve_once("/", response("200 OK", "{\"loggedIn\":true}"));
            let answer = block_on(read(url, &session()));
            assert_eq!(answer, Ok(json!({ "loggedIn": true })));
        }

        #[test]
        fn 쿠키를_못_읽고_받은_답은_로그인_여부를_모름으로_바꾼다() {
            let answer = login_unknown(json!({ "loggedIn": false, "comments": [] }));
            assert_eq!(answer, json!({ "loggedIn": null, "comments": [] }));
        }

        #[test]
        fn 상태_코드를_화면이_고를_수_있는_종류로_바꾼다() {
            for (status, kind) in [
                ("401 Unauthorized", ErrorKind::Login),
                ("403 Forbidden", ErrorKind::Forbidden),
                ("404 Not Found", ErrorKind::Gone),
                ("302 Found", ErrorKind::Failed),
                ("500 Internal Server Error", ErrorKind::Failed),
                // 이유 없는 400
                ("400 Bad Request", ErrorKind::Failed),
            ] {
                let (url, _server) = serve_once("/", response(status, ""));
                let answer = block_on(request(Method::POST, url, &session(), None));
                assert_eq!(answer.unwrap_err().kind, kind, "{status}");
            }
        }

        #[test]
        fn 규칙_위반은_서버가_준_이유를_전한다() {
            let (url, _server) =
                serve_once("/", response("400 Bad Request", "{\"detail\":\"이유\"}"));
            let error = block_on(request(Method::POST, url, &session(), None)).unwrap_err();
            // 화면(replay-api.ts)이 읽는 모양
            assert_eq!(
                serde_json::to_value(error).unwrap(),
                json!({ "kind": "rejected", "message": "이유" })
            );
        }

        #[test]
        fn 서버에_닿지_않으면_failed_다() {
            // 포트 1 에는 서버가 없다
            let closed = Url::parse("http://127.0.0.1:1/").unwrap();
            let error = block_on(read(closed, &session())).unwrap_err();
            assert_eq!(error.kind, ErrorKind::Failed);
        }
    }
}
