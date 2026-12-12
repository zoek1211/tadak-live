//! 모바일 메인 웹뷰의 이동 규칙(스펙 가정 6). 판단만 하는 순수 함수라 `cargo test` 로 확인한다.
//!
//! - 허용 출처(우리 서버, 앱 로컬 화면, 디버그 빌드의 개발 서버)는 웹뷰 안에서 이동한다.
//! - 그 밖의 `http(s)` 주소와 `mailto:` 는 웹뷰에서 열지 않고 기본 브라우저(메일 앱)로 넘긴다.
//! - `tadak-external:<주소>` 는 앱 초기화 스크립트가 `target="_blank"` 링크와 `window.open` 을 바꿔 보낸 것이다.
//!   iOS·Android 에는 새 창 처리기(`on_new_window`)가 없어서 이 우회로를 쓴다. 안의 주소를 같은 규칙으로 브라우저에 넘긴다.
//! - `file:`·`tel:`·`intent:` 등 나머지 스킴은 열지 않고 버린다.
#![cfg_attr(not(mobile), allow(dead_code))]

use percent_encoding::percent_decode_str;
use url::Url;

/// 앱 초기화 스크립트와 약속한 스킴. 이 스킴의 이동은 웹뷰가 실제로 하지 않고, 안의 주소를 브라우저로 넘긴다.
pub const EXTERNAL_SCHEME: &str = "tadak-external";

/// 이동 요청 하나에 대한 결정.
#[derive(Debug, PartialEq, Eq)]
pub enum Decision {
    /// 웹뷰 안에서 이동한다.
    Allow,
    /// 웹뷰 이동은 취소하고 이 주소를 기본 브라우저(또는 메일 앱)로 연다.
    OpenExternal(Url),
    /// 이동을 취소하고 아무것도 열지 않는다.
    Block,
}

/// 출처 비교용 (스킴, 호스트, 포트). `tauri://localhost` 같은 사용자 스킴은 `Url::origin()` 이 불투명(opaque)이라 직접 비교한다.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct Origin {
    scheme: String,
    host: Option<String>,
    port: Option<u16>,
}

impl Origin {
    /// 주소에서 출처를 뽑는다. 경로·쿼리는 버린다.
    pub fn of(url: &Url) -> Self {
        Self {
            scheme: url.scheme().to_string(),
            host: url.host_str().map(str::to_string),
            port: url.port_or_known_default(),
        }
    }

    /// 문자열 주소의 출처. 설정 값(빌드 환경 변수 등)이 주소가 아니면 None.
    pub fn parse(url: &str) -> Option<Self> {
        Url::parse(url).ok().map(|u| Self::of(&u))
    }
}

/// 브라우저(메일 앱)로 넘겨도 되는 주소인가. 원격 페이지가 고른 주소이므로 스킴을 좁힌다.
fn external_ok(url: &Url) -> bool {
    matches!(url.scheme(), "http" | "https" | "mailto")
}

/// 이동하려는 주소에 대한 결정. `allowed` 는 웹뷰 안에서 이동해도 되는 출처 목록이다.
pub fn decide(url: &Url, allowed: &[Origin]) -> Decision {
    match url.scheme() {
        EXTERNAL_SCHEME => {
            // "tadak-external:" 뒤는 encodeURIComponent 로 감싼 원래 주소다
            let inner = percent_decode_str(url.path()).decode_utf8_lossy();
            match Url::parse(&inner) {
                Ok(target) if external_ok(&target) => Decision::OpenExternal(target),
                _ => Decision::Block,
            }
        }
        // iOS 는 iframe 안의 이동도 이 규칙을 거친다(메인 프레임 구분 없음). 페이지 안 빈 프레임·blob 은 막지 않는다
        "about" | "blob" => Decision::Allow,
        "mailto" => Decision::OpenExternal(url.clone()),
        _ if allowed.contains(&Origin::of(url)) => Decision::Allow,
        "http" | "https" => Decision::OpenExternal(url.clone()),
        _ => Decision::Block,
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn allowed() -> Vec<Origin> {
        [
            "https://tadak.zoek.im",
            "tauri://localhost",
            "http://tauri.localhost",
        ]
        .iter()
        .filter_map(|o| Origin::parse(o))
        .collect()
    }

    fn decide_str(url: &str) -> Decision {
        decide(&Url::parse(url).unwrap(), &allowed())
    }

    fn external(url: &str) -> Decision {
        Decision::OpenExternal(Url::parse(url).unwrap())
    }

    #[test]
    fn 우리_서버와_앱_로컬_화면은_웹뷰_안에서_이동한다() {
        assert_eq!(decide_str("https://tadak.zoek.im/live/3"), Decision::Allow);
        assert_eq!(decide_str("tauri://localhost/"), Decision::Allow);
        assert_eq!(
            decide_str("http://tauri.localhost/index.html"),
            Decision::Allow
        );
    }

    #[test]
    fn 다른_도메인은_브라우저로_넘긴다() {
        assert_eq!(
            decide_str("https://example.com/a"),
            external("https://example.com/a")
        );
        // 같은 호스트라도 스킴이나 포트가 다르면 다른 출처다
        assert_eq!(
            decide_str("http://tadak.zoek.im/"),
            external("http://tadak.zoek.im/")
        );
        assert_eq!(
            decide_str("https://tadak.zoek.im:8443/"),
            external("https://tadak.zoek.im:8443/")
        );
    }

    #[test]
    fn 메일_링크는_메일_앱으로_넘긴다() {
        assert_eq!(
            decide_str("mailto:help@zoek.im"),
            external("mailto:help@zoek.im")
        );
    }

    #[test]
    fn 새_창_요청은_안의_주소를_브라우저로_넘긴다() {
        let wrapped = "tadak-external:https%3A%2F%2Ftadak.zoek.im%2Fterms%3Fa%3D1";
        // 우리 서버 주소라도 새 창 요청이면 브라우저로: 같은 창 이동은 회원가입 입력값을 날린다
        assert_eq!(
            decide_str(wrapped),
            external("https://tadak.zoek.im/terms?a=1")
        );
    }

    #[test]
    fn 새_창_요청이라도_허용하지_않는_스킴은_버린다() {
        assert_eq!(
            decide_str("tadak-external:javascript%3Aalert(1)"),
            Decision::Block
        );
        assert_eq!(
            decide_str("tadak-external:file%3A%2F%2F%2Fetc%2Fpasswd"),
            Decision::Block
        );
        assert_eq!(decide_str("tadak-external:%E0%A4%A"), Decision::Block);
    }

    #[test]
    fn 페이지_안의_빈_프레임과_blob_은_막지_않는다() {
        assert_eq!(decide_str("about:blank"), Decision::Allow);
        assert_eq!(
            decide_str("blob:https://tadak.zoek.im/1234"),
            Decision::Allow
        );
    }

    #[test]
    fn 그_밖의_스킴은_열지_않고_버린다() {
        for url in [
            "file:///etc/passwd",
            "tel:010",
            "intent://x#Intent;end",
            "data:text/html,hi",
            "javascript:alert(1)",
        ] {
            assert_eq!(decide_str(url), Decision::Block, "{url}");
        }
    }
}
