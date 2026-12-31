//! 앱 웹뷰 User-Agent 끝에 붙이는 앱 표시(`TadakLiveApp (ios)`·`(macos)` 등). 스펙 SPEC-mobile-app.md 가정 9, 이슈 #110·#117.
//! 서버는 이 표시를 보고 "앱 목록으로" 막대를 그리고 "앱 받기"를 숨긴다. 기본 UA 는 웹 화면(JS)이 넘겨주므로 믿지 않고 검사한다.
//! 문자열을 만드는 순수 함수라 `cargo test` 로 확인하고, 웹뷰에 넣는 일은 app_marker.rs 의 명령이 한다.

/// 받은 기본 UA 의 길이 상한(바이트). 보통 UA 는 200자 안팎이라 넉넉하고, 헤더를 부풀리는 값은 막는다.
pub const MAX_BASE_LEN: usize = 512;

/// 앱 표시를 붙일 플랫폼. 데스크톱을 macOS·Windows 로 나누는 이유: 앱 로컬 화면의 주소가 달라 서버의 막대가 갈 곳이 다르다.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum AppPlatform {
    Ios,
    Android,
    Macos,
    Windows,
}

impl AppPlatform {
    /// 모든 플랫폼. 기존 표시를 뗄 때 이 목록을 돈다.
    const ALL: [AppPlatform; 4] = [
        AppPlatform::Ios,
        AppPlatform::Android,
        AppPlatform::Macos,
        AppPlatform::Windows,
    ];

    /// 이 플랫폼의 앱 표시. 서버(AppClient.java)와 약속한 문자열이라 바꾸면 서버도 같이 바꿔야 한다.
    pub fn marker(self) -> &'static str {
        match self {
            AppPlatform::Ios => "TadakLiveApp (ios)",
            AppPlatform::Android => "TadakLiveApp (android)",
            AppPlatform::Macos => "TadakLiveApp (macos)",
            AppPlatform::Windows => "TadakLiveApp (windows)",
        }
    }

    /// 이 빌드가 도는 플랫폼. 웹 화면이 알려 주는 값이 아니라 컴파일 대상으로 정한다(원격에서 바꿀 수 없음).
    /// 지원하지 않는 대상(Linux)이면 None: 서버가 모르는 표시를 만들지 않는다.
    pub fn current() -> Option<Self> {
        match std::env::consts::OS {
            "ios" => Some(AppPlatform::Ios),
            "android" => Some(AppPlatform::Android),
            "macos" => Some(AppPlatform::Macos),
            "windows" => Some(AppPlatform::Windows),
            _ => None,
        }
    }
}

/// 받은 기본 UA 를 거부한 이유.
#[derive(Debug, PartialEq, Eq)]
pub enum UaError {
    /// `MAX_BASE_LEN` 바이트를 넘는다.
    TooLong,
    /// CR·LF 등 제어문자가 있다. 헤더 값에 들어가면 헤더를 쪼개는 공격(헤더 주입)이 될 수 있다.
    ControlChar,
}

impl std::fmt::Display for UaError {
    fn fmt(&self, f: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        match self {
            UaError::TooLong => write!(f, "User-Agent 가 {MAX_BASE_LEN}바이트를 넘습니다"),
            UaError::ControlChar => write!(f, "User-Agent 에 제어문자가 있습니다"),
        }
    }
}

/// 기본 UA 에서 앱 표시를 모두 떼고, `platform` 의 표시를 끝에 한 번만 붙인다.
/// 같은 값을 다시 넣어도 결과가 같다(멱등): 화면을 다시 불러 명령이 여러 번 불려도 표시가 쌓이지 않는다.
pub fn with_app_marker(base: &str, platform: AppPlatform) -> Result<String, UaError> {
    // 검사를 먼저 한다: 잘못된 입력으로는 아무것도 만들지 않는다
    if base.len() > MAX_BASE_LEN {
        return Err(UaError::TooLong);
    }
    if base.chars().any(char::is_control) {
        return Err(UaError::ControlChar);
    }
    // 표시를 공백으로 바꾼 뒤 공백을 한 칸으로 모은다. 가운데 있던 표시를 떼도 "A  B" 처럼 두 칸이 남지 않는다
    let stripped = AppPlatform::ALL
        .iter()
        .fold(base.to_string(), |ua, p| ua.replace(p.marker(), " "));
    let tokens: Vec<&str> = stripped.split_whitespace().collect();
    let mut ua = tokens.join(" ");
    if !ua.is_empty() {
        ua.push(' ');
    }
    ua.push_str(platform.marker());
    Ok(ua)
}

#[cfg(test)]
mod tests {
    use super::*;

    const IOS_UA: &str = "Mozilla/5.0 (iPhone; CPU iPhone OS 18_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Mobile/15E148";

    #[test]
    fn 기본_ua_끝에_ios_표시를_붙인다() {
        assert_eq!(
            with_app_marker(IOS_UA, AppPlatform::Ios).unwrap(),
            format!("{IOS_UA} TadakLiveApp (ios)")
        );
    }

    #[test]
    fn android_표시도_붙인다() {
        assert_eq!(
            with_app_marker("Mozilla/5.0", AppPlatform::Android).unwrap(),
            "Mozilla/5.0 TadakLiveApp (android)"
        );
    }

    #[test]
    fn 데스크톱은_macos_와_windows_표시를_따로_붙인다() {
        assert_eq!(
            with_app_marker("Mozilla/5.0", AppPlatform::Macos).unwrap(),
            "Mozilla/5.0 TadakLiveApp (macos)"
        );
        assert_eq!(
            with_app_marker("Mozilla/5.0", AppPlatform::Windows).unwrap(),
            "Mozilla/5.0 TadakLiveApp (windows)"
        );
    }

    #[test]
    fn 테스트가_도는_플랫폼을_컴파일_대상으로_안다() {
        // cargo test 는 CI 에서 macOS·Windows 로 돈다(desktop.yml)
        #[cfg(target_os = "macos")]
        assert_eq!(AppPlatform::current(), Some(AppPlatform::Macos));
        #[cfg(windows)]
        assert_eq!(AppPlatform::current(), Some(AppPlatform::Windows));
    }

    #[test]
    fn 여러_번_불러도_같다() {
        let once = with_app_marker(IOS_UA, AppPlatform::Ios).unwrap();
        let twice = with_app_marker(&once, AppPlatform::Ios).unwrap();
        assert_eq!(once, twice);
    }

    #[test]
    fn 다른_플랫폼_표시는_이_기기_표시로_바뀐다() {
        let ua = format!("{IOS_UA} TadakLiveApp (android)");
        assert_eq!(
            with_app_marker(&ua, AppPlatform::Ios).unwrap(),
            format!("{IOS_UA} TadakLiveApp (ios)")
        );
    }

    #[test]
    fn 가운데_표시를_떼도_공백이_두_칸_남지_않는다() {
        assert_eq!(
            with_app_marker(
                "A TadakLiveApp (ios) B TadakLiveApp (ios)",
                AppPlatform::Ios
            )
            .unwrap(),
            "A B TadakLiveApp (ios)"
        );
    }

    #[test]
    fn 빈_ua_면_표시만_남는다() {
        assert_eq!(
            with_app_marker("", AppPlatform::Ios).unwrap(),
            "TadakLiveApp (ios)"
        );
    }

    #[test]
    fn 상한_길이는_받고_한_바이트_넘으면_거부한다() {
        assert!(with_app_marker(&"a".repeat(MAX_BASE_LEN), AppPlatform::Ios).is_ok());
        assert_eq!(
            with_app_marker(&"a".repeat(MAX_BASE_LEN + 1), AppPlatform::Ios),
            Err(UaError::TooLong)
        );
    }

    #[test]
    fn 제어문자가_있으면_거부한다() {
        for bad in ["a\r\nX-Evil: 1", "a\nb", "a\0b", "a\tb"] {
            assert_eq!(
                with_app_marker(bad, AppPlatform::Ios),
                Err(UaError::ControlChar),
                "{bad:?}"
            );
        }
    }
}
