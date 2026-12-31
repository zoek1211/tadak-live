//! iOS 당겨서 새로 고침(#109). 메인 WKWebView 의 스크롤 뷰에 iOS 기본 `UIRefreshControl` 을 붙이고,
//! 맨 위에서 당기면 지금 페이지를 다시 불러온다. 앱 목록·다시 보기·라이브 시청·로그인 등 메인 웹뷰의 모든 화면에서 같다.
//! 카메라나 마이크가 켜져 있으면(불 피우기) 새로 고치지 않는다: 방송이 끊긴다.
//! Tauri 설정에 이 옵션이 없어 스와이프 뒤로 가기(lib.rs)처럼 `with_webview` 로 직접 붙인다.
//!
//! 스크롤 중간에서는 당겨도 작동하지 않는다: `UIRefreshControl` 은 맨 위에서 더 당길 때만(overscroll) 동작하는 iOS 기본 컨트롤이다.

use objc2::rc::Retained;
use objc2::runtime::{AnyClass, AnyObject, NSObject};
use objc2::{ClassType, define_class, msg_send, sel};

/// `UIControlEventValueChanged`(1 << 12). 당김이 끝나 새로 고침이 시작될 때 컨트롤이 보내는 이벤트다.
const UI_CONTROL_EVENT_VALUE_CHANGED: usize = 1 << 12;

/// 새로 고침 표시를 닫기까지 기다리는 시간(초). 한 바퀴 보였다가 자연스럽게 닫힐 만큼만 둔다.
const END_REFRESHING_DELAY_SECONDS: f64 = 0.4;

/// 컨트롤에서 위로 올라가며 찾을 최대 깊이. 지금은 두 단계(스크롤 뷰 → WKWebView)지만 내부 계층은 공개 계약이 아니라 여유를 둔다.
const MAX_SUPERVIEW_DEPTH: usize = 8;

define_class!(
    /// `UIRefreshControl` 의 동작(target-action)을 받는 작은 Objective-C 클래스. UIKit 은 블록(클로저)이 아니라
    /// "객체 + 셀렉터"로 알려 주므로 셀렉터 `refresh:` 를 가진 객체가 필요하다. 상태(ivar)는 두지 않는다:
    /// 어느 웹뷰인지는 보낸 컨트롤의 부모(스크롤 뷰 → WKWebView)로 찾는다.
    #[unsafe(super(NSObject))]
    #[name = "TadakRefreshTarget"]
    struct RefreshTarget;

    impl RefreshTarget {
        /// 당김이 끝나면 불린다(메인 스레드). 웹뷰를 다시 불러오고, 돌던 표시를 조금 뒤에 닫는다.
        #[unsafe(method(refresh:))]
        fn refresh(&self, sender: &AnyObject) {
            // SAFETY: sender 는 우리가 붙인 UIRefreshControl 이다. superview·isKindOfClass·reload·performSelector 는
            // UIKit·WebKit·NSObject 공개 API 이고, UIKit 이 메인 스레드에서 이 메서드를 부른다.
            unsafe {
                let web = find_web_view(sender);
                // 방송 중(미리보기 포함)이면 당겨도 표시만 닫는다
                if let Some(web) = web.as_ref().filter(|web| !crate::ios_go_live::capturing(web)) {
                    // reload 는 WKNavigation 을 돌려주지만 쓰지 않는다
                    let _: Option<Retained<AnyObject>> = msg_send![web, reload];
                }
                // 뷰 계층이 바뀌어 못 찾으면 표시만 돌다 닫히는 조용한 고장이 되므로, 개발 빌드에서는 원인을 남긴다
                #[cfg(debug_assertions)]
                if web.is_none() {
                    debug_log("당긴 컨트롤 위에서 WKWebView 를 찾지 못해 새로 고침하지 않았습니다");
                }
                // 표시를 같은 이벤트 처리 안에서 바로 닫으면 당기던 애니메이션과 겹쳐 툭 끊기거나 화면이 튈 수 있어
                // 0.4초(END_REFRESHING_DELAY_SECONDS) 뒤로 미룬다. 로딩 끝(navigation delegate)은 Tauri(wry)가 쥐고 있어 그때까지 기다릴 수는 없다
                let _: () = msg_send![
                    sender,
                    performSelector: sel!(endRefreshing),
                    withObject: None::<&AnyObject>,
                    afterDelay: END_REFRESHING_DELAY_SECONDS
                ];
            }
        }
    }
);

/// 당긴 컨트롤이 붙은 WKWebView 를 부모 뷰를 따라 올라가며 찾는다. "두 단계 위"를 가정하지 않고 클래스로 확인해,
/// iOS 가 스크롤 뷰 안 계층을 바꿔도 버틴다(WKWebView 의 내부 뷰 계층은 Apple 이 약속한 계약이 아니다).
///
/// # Safety
/// `view` 는 살아 있는 UIView 여야 하고, 메인 스레드에서 불러야 한다.
unsafe fn find_web_view(view: &AnyObject) -> Option<Retained<AnyObject>> {
    let web_view_class = AnyClass::get(c"WKWebView")?;
    // SAFETY: superview·isKindOfClass: 는 UIView·NSObject 공개 API 다
    unsafe {
        let mut current: Option<Retained<AnyObject>> = msg_send![view, superview];
        for _ in 0..MAX_SUPERVIEW_DEPTH {
            let candidate = current?;
            let is_web_view: bool = msg_send![&candidate, isKindOfClass: web_view_class];
            if is_web_view {
                return Some(candidate);
            }
            current = msg_send![&candidate, superview];
        }
    }
    None
}

#[cfg(debug_assertions)]
unsafe extern "C" {
    /// Foundation 의 NSLog. 가변 인자라 objc2-foundation 에 감싼 함수가 없어 직접 선언한다.
    fn NSLog(format: *const objc2_foundation::NSString, ...);
}

/// 개발 빌드에서 한 줄을 iOS 시스템 로그(unified log)에 남긴다. iOS 앱의 표준 오류(`eprintln!`)는
/// Mac 터미널로 오지 않지만 NSLog 는 Mac 의 콘솔 앱(기기 선택 후 "ios_refresh" 검색)에서 보인다.
#[cfg(debug_assertions)]
pub(crate) fn debug_log(message: &str) {
    let format = objc2_foundation::NSString::from_str("%@");
    let text = objc2_foundation::NSString::from_str(&format!("[ios_refresh] {message}"));
    // SAFETY: 형식 "%@" 에 맞춰 Objective-C 객체(NSString) 하나만 넘긴다. 사용자가 보낸 글자를 형식 자리에
    // 넣지 않으므로 형식 문자열 공격(%n 등)이 생기지 않는다
    unsafe { NSLog(&*format, &*text as *const objc2_foundation::NSString) };
}

/// 메인 웹뷰에 당겨서 새로 고침을 켠다. `window.with_webview` 안(메인 스레드)에서 WKWebView 포인터로 부른다.
///
/// # Safety
/// `wk_webview` 는 살아 있는 WKWebView 객체여야 하고, 메인 스레드에서 불러야 한다.
pub unsafe fn enable(wk_webview: *mut AnyObject) {
    let Some(control_class) = AnyClass::get(c"UIRefreshControl") else {
        return; // UIKit 이 없는 환경(일어나지 않음): 조용히 넘어간다
    };
    // SAFETY: 아래 메시지는 모두 공개 API(UIRefreshControl·UIControl·UIScrollView.refreshControl, iOS 10+)다.
    unsafe {
        let control: Retained<AnyObject> = msg_send![control_class, new];
        // 기본 스피너는 회색이라 앱의 어두운 바탕(--color-paper #110905)에서 흐리게 보인다. 웹 화면의 보조 글자색
        // (--color-muted #b8a99a)으로 칠해 앱과 같은 톤으로 또렷하게 한다. 앱 화면은 웹 tokens.css 를 그대로 쓰므로
        // 그 파일의 --color-muted 를 바꾸면 여기 값도 함께 맞춘다
        if let Some(color_class) = AnyClass::get(c"UIColor") {
            let tint: Retained<AnyObject> = msg_send![
                color_class,
                colorWithRed: 184.0_f64 / 255.0,
                green: 169.0_f64 / 255.0,
                blue: 154.0_f64 / 255.0,
                alpha: 1.0_f64
            ];
            let _: () = msg_send![&control, setTintColor: &*tint];
        }
        let target: Retained<RefreshTarget> = msg_send![RefreshTarget::class(), new];
        let _: () = msg_send![
            &control,
            addTarget: &*target,
            action: sel!(refresh:),
            forControlEvents: UI_CONTROL_EVENT_VALUE_CHANGED
        ];
        let scroll: Retained<AnyObject> = msg_send![wk_webview, scrollView];
        // wry 는 iOS 웹뷰를 만들 때 스크롤 바운스를 무조건 끈다(wry 0.57 wkwebview/mod.rs, setBounces(false)).
        // UIRefreshControl 은 맨 위에서 더 당겨지는(overscroll) 바운스로만 동작하므로 다시 켠다.
        // 이 함수는 웹뷰를 만든 뒤(with_webview)에 불리므로 wry 설정을 덮어쓴다
        let _: () = msg_send![&scroll, setBounces: true];
        // 내용이 화면보다 짧은 페이지(빈 목록·오류 화면)는 세로로 스크롤할 거리가 없어 바운스도 없다.
        // 그런 화면에서도 당길 수 있게 세로 바운스는 항상 켠다(가로는 그대로 둬 옆으로 흔들리지 않게 한다)
        // 결과: 이 웹뷰의 모든 화면(라이브 시청처럼 짧은 화면 포함)이 위아래 끝에서 고무줄처럼 늘어난다.
        // 그때 드러나는 곳은 underPageBackgroundColor(lib.rs)로 앱 배경색이라 띠가 생기지 않는다
        let _: () = msg_send![&scroll, setAlwaysBounceVertical: true];
        let _: () = msg_send![&scroll, setRefreshControl: &*control];
        // UIControl 은 target 을 약하게(retain 없이) 잡는다. 앱이 살아 있는 동안 메인 창은 하나뿐이라
        // 이 작은 객체 하나를 일부러 놓아 두어(leak) 해제되지 않게 한다
        std::mem::forget(target);
    }
}
