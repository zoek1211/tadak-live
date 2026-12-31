//! 메인 웹뷰(휴대폰·데스크톱)의 이동 규칙(SPEC-mobile-app.md 가정 6, SPEC-desktop-app.md 가정 5). 판단만 하는 순수 함수라 `cargo test` 로 확인한다.
//!
//! - 허용 출처(우리 서버, 앱 로컬 화면, 디버그 빌드의 개발 서버)는 웹뷰 안에서 이동한다.
//! - `tadak-external:<주소>` 는 앱 초기화 스크립트(external_links.js)가 **사용자가 누른** 앱 밖 링크
//!   (다른 출처 링크, mailto, `target="_blank"`, `window.open`)를 바꿔 보낸 것이다. 안의 주소가 `http(s)`·`mailto:` 면 브라우저(메일 앱)로 넘긴다.
//!   iOS·Android 에는 새 창 처리기(`on_new_window`)가 없어서 이 우회로를 쓴다. 데스크톱에는 있지만, macOS 는 새 창 요청도
//!   이 규칙을 먼저 거쳐 다른 출처면 여기서 막히므로 같은 우회로를 쓴다. 스크립트가 못 잡은 새 창 요청만 `new_window_target` 이 받는다.
//! - 감싸지 않은 다른 출처 이동은 막는다. iOS 는 iframe 이동도 이 규칙을 거쳐 사용자 클릭과 구분할 수 없으므로,
//!   페이지가 몰래 만든 이동(다른 출처 iframe·스크립트·리다이렉트)으로 누르지 않은 Safari 가 뜨지 않게 한다.
//! - `file:`·`tel:`·`intent:` 등 나머지 스킴은 열지 않고 버린다.

use percent_encoding::percent_decode_str;
use url::Url;

/// 앱 초기화 스크립트와 약속한 스킴. 이 스킴의 이동은 웹뷰가 실제로 하지 않고, 안의 주소를 브라우저로 넘긴다.
pub const EXTERNAL_SCHEME: &str = "tadak-external";

/// 앱 로컬 화면의 출처. macOS·iOS 는 tauri://localhost, Windows·Android 는 http(s)://tauri.localhost.
const LOCAL_ORIGINS: [&str; 3] = [
    "tauri://localhost",
    "http://tauri.localhost",
    "https://tauri.localhost",
];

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

/// 웹뷰 안에서 이동해도 되는 출처: 서버, 앱 로컬 화면, 그리고 디버그 빌드에서만 개발 서버(`pnpm tauri dev`).
/// `debug` 는 부르는 쪽이 `cfg!(debug_assertions)` 로 넘긴다: 릴리스 앱이 localhost 의 아무 서버로나 이동하지 않게 한다.
pub fn allowed_origins(api_base: &str, dev_url: Option<&Url>, debug: bool) -> Vec<Origin> {
    std::iter::once(api_base)
        .chain(LOCAL_ORIGINS)
        .filter_map(Origin::parse)
        .chain(dev_url.filter(|_| debug).map(Origin::of))
        .collect()
}

/// 새 창 요청(데스크톱의 `on_new_window`)에서 브라우저로 열 주소. 앱 창은 하나라 새 창은 만들지 않는다.
/// 원격 페이지가 고른 주소이므로 `http(s)` 만 넘기고, 나머지(`file:`·`about:` 등)는 None 으로 버린다.
#[cfg_attr(mobile, allow(dead_code))]
pub fn new_window_target(url: &Url) -> Option<&Url> {
    matches!(url.scheme(), "http" | "https").then_some(url)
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
        _ if allowed.contains(&Origin::of(url)) => Decision::Allow,
        // 감싸지 않은 다른 출처(http(s)·mailto 포함): 사용자가 누른 링크라면 초기화 스크립트가 감쌌을 것이다
        _ => Decision::Block,
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn allowed() -> Vec<Origin> {
        allowed_origins("https://tadak.zoek.im", None, false)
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
    fn 개발_서버는_디버그_빌드에서만_허용한다() {
        let dev = Url::parse("http://localhost:1420/").unwrap();
        let page = Url::parse("http://localhost:1420/index.html").unwrap();
        let api = "https://tadak.zoek.im";
        assert_eq!(
            decide(&page, &allowed_origins(api, Some(&dev), true)),
            Decision::Allow
        );
        assert_eq!(
            decide(&page, &allowed_origins(api, Some(&dev), false)),
            Decision::Block
        );
    }

    #[test]
    fn 토스_결제창은_앱_안에서_열리지_않는다() {
        // 데스크톱의 장작 넣기는 방송 화면을 브라우저로 연다(#117). 토스 출처를 허용 목록에 넣지 않는다
        for url in [
            "https://js.tosspayments.com/v2/standard",
            "https://pay.toss.im/",
        ] {
            assert_eq!(decide_str(url), Decision::Block, "{url}");
        }
    }

    #[test]
    fn 새_창_요청은_http_주소만_브라우저로_연다() {
        for url in [
            "https://tadak.zoek.im/live/3#donations",
            "http://example.com/",
        ] {
            let url = Url::parse(url).unwrap();
            assert_eq!(new_window_target(&url), Some(&url));
        }
        for url in [
            "file:///etc/passwd",
            "about:blank",
            "javascript:alert(1)",
            "tauri://localhost/",
        ] {
            assert_eq!(new_window_target(&Url::parse(url).unwrap()), None, "{url}");
        }
    }

    #[test]
    fn 감싸지_않은_다른_출처_이동은_막는다() {
        // 다른 출처 iframe·스크립트 이동: 사용자가 누르지 않았으니 Safari 를 띄우지 않는다
        assert_eq!(decide_str("https://example.com/a"), Decision::Block);
        assert_eq!(decide_str("mailto:help@zoek.im"), Decision::Block);
        // 같은 호스트라도 스킴이나 포트가 다르면 다른 출처다
        assert_eq!(decide_str("http://tadak.zoek.im/"), Decision::Block);
        assert_eq!(decide_str("https://tadak.zoek.im:8443/"), Decision::Block);
    }

    #[test]
    fn 초기화_스크립트와_약속한_표대로_브라우저로_넘긴다() {
        // desktop/test/external-links.json: Vitest 가 같은 표로 스크립트 쪽(wrapped 를 만드는지)을 확인한다
        let contract: serde_json::Value =
            serde_json::from_str(include_str!("../../test/external-links.json")).unwrap();
        let cases = contract["cases"].as_array().unwrap();
        assert!(!cases.is_empty());
        for case in cases {
            let wrapped = case["wrapped"].as_str().unwrap();
            let opens = case["opens"].as_str().unwrap();
            assert_eq!(decide_str(wrapped), external(opens), "{wrapped}");
        }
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
