//! 웹뷰 쿠키 가운데 어떤 주소로 보내도 되는 것만 고르는 규칙(RFC 6265 5.1.3·5.1.4·5.4). 순수 함수라 `cargo test` 로 확인한다.
//!
//! 웹뷰 쿠키 저장소에는 다른 사이트의 쿠키(영상 출처, 결제창 등)도 섞여 있다. 브라우저가 하던 구분을 여기서 대신 해,
//! 서버 쿠키가 아닌 값이 우리 서버로, 또는 우리 쿠키가 암호화되지 않은 주소로 나가지 않게 한다.
//! 쿠키 이름은 보지 않는다: JSESSIONID 말고 자동 로그인 쿠키(#172)가 생겨도 그대로 함께 간다.
#![cfg_attr(
    not(any(target_os = "ios", target_os = "macos")),
    allow(dead_code) // Apple 이 아닌 곳은 웹뷰 API 가 주소로 이미 골라 준다
)]

use url::Url;

/// 웹뷰 쿠키 하나. 값이 로그인 열쇠라 실수로 로그에 찍히지 않게 `Debug` 를 일부러 붙이지 않는다.
pub struct StoredCookie {
    pub name: String,
    pub value: String,
    /// 점으로 시작하면 하위 도메인에도 보내는 쿠키, 아니면 그 호스트에만 보내는 쿠키(NSHTTPCookie 의 표기)
    pub domain: String,
    pub path: String,
    pub secure: bool,
}

/// `url` 로 보내도 되는 쿠키만 골라 (이름, 값)으로 돌려준다. 경로가 긴(더 구체적인) 쿠키가 앞에 온다.
pub fn cookies_for(url: &Url, cookies: Vec<StoredCookie>) -> Vec<(String, String)> {
    let mut matching: Vec<StoredCookie> = cookies
        .into_iter()
        .filter(|cookie| applies(cookie, url))
        .collect();
    // 이름이 같으면 서버는 보통 앞의 것을 쓴다. 안정 정렬이라 길이가 같으면 원래 순서를 지킨다
    matching.sort_by_key(|cookie| std::cmp::Reverse(cookie.path.len()));
    matching
        .into_iter()
        .map(|cookie| (cookie.name, cookie.value))
        .collect()
}

/// 쿠키 하나를 이 주소로 보내도 되는가.
fn applies(cookie: &StoredCookie, url: &Url) -> bool {
    let Some(host) = url.host_str() else {
        return false;
    };
    domain_matches(&cookie.domain, host)
        && path_matches(&cookie.path, url.path())
        // 브라우저에 따라 http://localhost 에는 Secure 쿠키를 보내기도 하지만, WebKit 처럼 https 에만 보낸다
        && (!cookie.secure || url.scheme() == "https")
}

/// 도메인 규칙. 점으로 시작하는 도메인만 하위 도메인까지 맞는다.
fn domain_matches(domain: &str, host: &str) -> bool {
    // url 은 호스트를 소문자로 바꿔 주지만 쿠키의 도메인은 서버가 적은 그대로일 수 있다
    let domain = domain.to_ascii_lowercase();
    match domain.strip_prefix('.') {
        // ".zoek.im" 은 zoek.im 과 tadak.zoek.im 에 맞고, evilzoek.im 에는 맞지 않는다(앞 글자가 점이어야 한다)
        Some(parent) => host == parent || host.ends_with(&domain),
        None => host == domain,
    }
}

/// 경로 규칙. "/api" 는 /api 와 /api/x 에 맞고 /apix 에는 맞지 않는다.
fn path_matches(cookie_path: &str, path: &str) -> bool {
    match path.strip_prefix(cookie_path) {
        Some(rest) => rest.is_empty() || cookie_path.ends_with('/') || rest.starts_with('/'),
        None => false,
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    /// 서버 쿠키의 보통 모양에서 필요한 값만 바꿔 쓴다. 이름을 값으로도 쓴다.
    fn cookie(name: &str, domain: &str, path: &str, secure: bool) -> StoredCookie {
        StoredCookie {
            name: name.into(),
            value: name.into(),
            domain: domain.into(),
            path: path.into(),
            secure,
        }
    }

    /// 이 쿠키가 주소로 나가는가.
    fn sent(url: &str, domain: &str, path: &str, secure: bool) -> bool {
        !cookies_for(
            &Url::parse(url).unwrap(),
            vec![cookie("a", domain, path, secure)],
        )
        .is_empty()
    }

    const STATUS: &str = "https://tadak.zoek.im/api/login-status";

    #[test]
    fn 우리_서버의_쿠키는_이름과_상관없이_모두_고른다() {
        let picked = cookies_for(
            &Url::parse(STATUS).unwrap(),
            vec![
                cookie("JSESSIONID", "tadak.zoek.im", "/", true),
                cookie("other", "example.com", "/", false),
                cookie("remember-me", "tadak.zoek.im", "/", true),
            ],
        );
        let names: Vec<&str> = picked.iter().map(|(name, _)| name.as_str()).collect();
        assert_eq!(names, ["JSESSIONID", "remember-me"]);
    }

    #[test]
    fn 도메인은_점으로_시작할_때만_하위_도메인에_맞는다() {
        assert!(sent(STATUS, ".zoek.im", "/", true));
        assert!(sent(STATUS, ".tadak.zoek.im", "/", true));
        assert!(sent(STATUS, "Tadak.zoek.im", "/", true));
        assert!(!sent(STATUS, "zoek.im", "/", true));
        assert!(!sent(STATUS, "a.tadak.zoek.im", "/", true));
        assert!(!sent("https://evilzoek.im/", ".zoek.im", "/", true));
    }

    #[test]
    fn 경로는_칸_단위로_맞는다() {
        assert!(sent(STATUS, "tadak.zoek.im", "/api", true));
        assert!(sent(STATUS, "tadak.zoek.im", "/api/", true));
        assert!(sent(STATUS, "tadak.zoek.im", "/api/login-status", true));
        assert!(!sent(STATUS, "tadak.zoek.im", "/ap", true));
        assert!(!sent(STATUS, "tadak.zoek.im", "/live", true));
    }

    #[test]
    fn secure_쿠키는_https_로만_나간다() {
        let local = "http://localhost:8080/api/login-status";
        assert!(!sent(local, "localhost", "/", true));
        // 로컬 개발 서버(HTTP)의 쿠키는 Secure 가 아니라서 나간다. 쿠키는 포트를 구분하지 않는다
        assert!(sent(local, "localhost", "/", false));
    }

    #[test]
    fn 경로가_긴_쿠키가_앞에_온다() {
        let picked = cookies_for(
            &Url::parse(STATUS).unwrap(),
            vec![
                cookie("wide", "tadak.zoek.im", "/", true),
                cookie("narrow", "tadak.zoek.im", "/api", true),
            ],
        );
        assert_eq!(picked[0].0, "narrow");
    }
}
