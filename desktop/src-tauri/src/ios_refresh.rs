//! iOS 당겨서 새로 고침(#109). 메인 WKWebView 의 스크롤 뷰에 iOS 기본 `UIRefreshControl` 을 붙이고,
//! 맨 위에서 당기면 지금 페이지를 다시 불러온다. 앱 목록·다시 보기·라이브 시청·로그인 등 메인 웹뷰의 모든 화면에서 같다.
//! Tauri 설정에 이 옵션이 없어 스와이프 뒤로 가기(lib.rs)처럼 `with_webview` 로 직접 붙인다.
//!
//! 스크롤 중간에서는 당겨도 작동하지 않는다: `UIRefreshControl` 은 맨 위에서 더 당길 때만(overscroll) 동작하는 iOS 기본 컨트롤이다.

use objc2::rc::Retained;
use objc2::runtime::{AnyClass, AnyObject, NSObject};
use objc2::{ClassType, define_class, msg_send, sel};

/// `UIControlEventValueChanged`(1 << 12). 당김이 끝나 새로 고침이 시작될 때 컨트롤이 보내는 이벤트다.
const UI_CONTROL_EVENT_VALUE_CHANGED: usize = 1 << 12;

define_class!(
    /// `UIRefreshControl` 의 동작(target-action)을 받는 작은 Objective-C 클래스. UIKit 은 블록(클로저)이 아니라
    /// "객체 + 셀렉터"로 알려 주므로 셀렉터 `refresh:` 를 가진 객체가 필요하다. 상태(ivar)는 두지 않는다:
    /// 어느 웹뷰인지는 보낸 컨트롤의 부모(스크롤 뷰 → WKWebView)로 찾는다.
    #[unsafe(super(NSObject))]
    #[name = "TadakRefreshTarget"]
    struct RefreshTarget;

    impl RefreshTarget {
        /// 당김이 끝나면 불린다(메인 스레드). 웹뷰를 다시 불러오고 돌던 표시를 멈춘다.
        #[unsafe(method(refresh:))]
        fn refresh(&self, sender: &AnyObject) {
            // SAFETY: sender 는 우리가 붙인 UIRefreshControl 이다. superview·reload·endRefreshing 은 UIKit·WebKit 공개 API 이고
            // UIKit 이 메인 스레드에서 이 메서드를 부른다.
            unsafe {
                // 컨트롤의 부모는 WKWebView 의 스크롤 뷰, 그 부모가 WKWebView 다
                let scroll: Option<Retained<AnyObject>> = msg_send![sender, superview];
                let web: Option<Retained<AnyObject>> = scroll.and_then(|s| msg_send![&s, superview]);
                if let Some(web) = web {
                    let responds: bool = msg_send![&web, respondsToSelector: sel!(reload)];
                    if responds {
                        // reload 는 WKNavigation 을 돌려주지만 쓰지 않는다
                        let _: Option<Retained<AnyObject>> = msg_send![&web, reload];
                    }
                }
                // 페이지 로딩 끝을 기다리지 않고 바로 멈춘다: 다시 그려지는 화면이 곧 진행 표시다.
                // 로딩 끝(navigation delegate)은 Tauri(wry)가 쥐고 있어 여기서 받을 수 없다
                let _: () = msg_send![sender, endRefreshing];
            }
        }
    }
);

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
        let target: Retained<RefreshTarget> = msg_send![RefreshTarget::class(), new];
        let _: () = msg_send![
            &control,
            addTarget: &*target,
            action: sel!(refresh:),
            forControlEvents: UI_CONTROL_EVENT_VALUE_CHANGED
        ];
        let scroll: Retained<AnyObject> = msg_send![wk_webview, scrollView];
        let _: () = msg_send![&scroll, setRefreshControl: &*control];
        // UIControl 은 target 을 약하게(retain 없이) 잡는다. 앱이 살아 있는 동안 메인 창은 하나뿐이라
        // 이 작은 객체 하나를 일부러 놓아 두어(leak) 해제되지 않게 한다
        std::mem::forget(target);
    }
}
