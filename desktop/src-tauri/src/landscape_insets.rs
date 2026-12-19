//! iPhone 가로 모드 safe area 보정값 계산(#120). 창이 준 safe area 숫자에서 뷰 컨트롤러에 넣을 보정값을 만든다.
//! 숫자만 다루는 순수 함수라 기기 없이 `cargo test` 로 확인하고, UIKit 에 묻고 넣는 일은 lib.rs
//! (`fix_landscape_safe_area`)가 한다. 실기기로 확인하지 못한 경우(홈 버튼 iPhone)도 여기 테스트로 잡아 둔다.
#![cfg_attr(not(target_os = "ios"), allow(dead_code))]

/// 가로 모드에서 홈 바가 차지하는 아래쪽 높이(pt). 세로(34)보다 얇다.
const LANDSCAPE_HOME_BAR: f64 = 21.0;

/// UIEdgeInsets 와 같은 배치의 값(위·왼쪽·아래·오른쪽, pt). iOS 에서는 objc2 로 UIKit 과 그대로 주고받는다.
#[repr(C)]
#[derive(Debug, Clone, Copy, PartialEq)]
pub struct EdgeInsets {
    pub top: f64,
    pub left: f64,
    pub bottom: f64,
    pub right: f64,
}

impl EdgeInsets {
    /// 보정 없음.
    pub const ZERO: Self = Self {
        top: 0.0,
        left: 0.0,
        bottom: 0.0,
        right: 0.0,
    };
}

// objc2 로 구조체를 주고받으려면 Objective-C 형식(Encoding)이 필요하다
// SAFETY: 필드 순서·타입이 UIEdgeInsets(CGFloat 4개, 64비트에서 double)와 같다
#[cfg(target_os = "ios")]
unsafe impl objc2::Encode for EdgeInsets {
    const ENCODING: objc2::Encoding = objc2::Encoding::Struct(
        "UIEdgeInsets",
        &[
            <f64 as objc2::Encode>::ENCODING,
            <f64 as objc2::Encode>::ENCODING,
            <f64 as objc2::Encode>::ENCODING,
            <f64 as objc2::Encode>::ENCODING,
        ],
    );
}

/// 창의 safe area(`window`)와 세로 방향이 좁은지(`vertically_compact`, iPhone 가로)를 받아
/// `additionalSafeAreaInsets` 에 넣을 보정값("원하는 값 - 창 값")을 돌려준다.
///
/// 보정하는 경우는 하나다: 가로인데 창이 세로 때 값을 그대로 줄 때(위쪽만 있고 옆이 0).
/// 원하는 가로 값은 위 0, 아래는 홈 바 높이(21)까지, 옆은 세로의 위쪽 값이다.
/// 옆 여백은 노치·다이내믹 아일랜드 기기(세로에서 아래에 홈 바가 있다)에만 넣는다.
/// 홈 버튼 기기(iPhone SE, 세로 값 {위 20, 아래 0})는 가로에서 옆을 가리는 것이 없다.
/// 그 밖(세로, iPad, 창이 이미 바른 가로 값을 줄 때)에는 보정하지 않는다.
pub fn landscape_correction(window: EdgeInsets, vertically_compact: bool) -> EdgeInsets {
    let stale_portrait = window.top > 0.0 && window.left == 0.0 && window.right == 0.0;
    if !vertically_compact || !stale_portrait {
        return EdgeInsets::ZERO;
    }
    let has_home_bar = window.bottom > 0.0;
    let side = if has_home_bar { window.top } else { 0.0 };
    EdgeInsets {
        top: -window.top,
        left: side,
        bottom: window.bottom.min(LANDSCAPE_HOME_BAR) - window.bottom,
        right: side,
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    /// 테스트용 짧은 생성자(위, 왼쪽, 아래, 오른쪽).
    fn insets(top: f64, left: f64, bottom: f64, right: f64) -> EdgeInsets {
        EdgeInsets {
            top,
            left,
            bottom,
            right,
        }
    }

    /// 창 값에 보정값을 더한 결과(뷰가 실제로 받는 safe area).
    fn applied(window: EdgeInsets, compact: bool) -> EdgeInsets {
        let c = landscape_correction(window, compact);
        insets(
            window.top + c.top,
            window.left + c.left,
            window.bottom + c.bottom,
            window.right + c.right,
        )
    }

    #[test]
    fn 다이내믹_아일랜드_기기_가로는_위를_없애고_옆과_홈_바를_둔다() {
        // 실기기 로그(iPhone 17, 2026-12-19): 가로에서 창 값 {62,0,34,0} → 보정 뒤 뷰 값 {0,62,21,62}
        assert_eq!(
            applied(insets(62.0, 0.0, 34.0, 0.0), true),
            insets(0.0, 62.0, 21.0, 62.0)
        );
    }

    #[test]
    fn 홈_버튼_기기_가로는_위만_없애고_옆_여백을_넣지_않는다() {
        // iPhone SE 세로 값 {위 20(상태 표시줄), 아래 0}. 실기기로 확인하지 못한 경우
        assert_eq!(applied(insets(20.0, 0.0, 0.0, 0.0), true), EdgeInsets::ZERO);
    }

    #[test]
    fn 세로에서는_보정하지_않는다() {
        assert_eq!(
            landscape_correction(insets(62.0, 0.0, 34.0, 0.0), false),
            EdgeInsets::ZERO
        );
    }

    #[test]
    fn 창이_바른_가로_값을_주면_보정하지_않는다() {
        // iOS 나 tao 가 고쳐진 경우: 위 0, 옆 62
        assert_eq!(
            landscape_correction(insets(0.0, 62.0, 21.0, 62.0), true),
            EdgeInsets::ZERO
        );
    }

    #[test]
    fn 창_값이_모두_0_이면_보정하지_않는다() {
        assert_eq!(
            landscape_correction(EdgeInsets::ZERO, true),
            EdgeInsets::ZERO
        );
    }
}
