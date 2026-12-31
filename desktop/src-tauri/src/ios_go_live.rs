//! iPhone 앱에서 불 피우기(송출)를 할 때 방송이 실수로 끊기지 않게 한다.
//!
//! - 카메라나 마이크가 켜져 있는 동안: 가장자리 스와이프(뒤로 가기)와 화면 자동 잠금을 끈다. 당겨서 새로 고침은
//!   ios_refresh.rs 가 `capturing` 을 보고 건너뛴다.
//! - 페이지가 부른 `confirm()` 을 iOS 확인 창으로 띄운다. WKWebView 는 창을 UI 델리게이트에 맡기는데 wry 의 델리게이트에는 그 메서드가
//!   없어, 없으면 늘 "취소"가 된다. 방송 화면을 떠날지 묻기(live/new.html)와 다시 보기 지우기가 이 창을 쓴다.
//!
//! macOS 의 leave_confirm.rs 와 달리 공개 API 만 쓴다: 이 앱은 App Store 심사를 받는다.
//! 원격 페이지에 Tauri 권한을 주지 않으려고, 방송 중인지는 페이지가 알리는 대신 웹뷰의 카메라 상태를 직접 본다.
use std::cell::Cell;
use std::ffi::c_void;
use std::rc::Rc;

use block2::{Block, RcBlock};
use objc2::ffi::class_addMethod;
use objc2::rc::Retained;
use objc2::runtime::{AnyClass, AnyObject, Bool, Imp, NSObject, Sel};
use objc2::{ClassType, define_class, msg_send, sel};
use objc2_foundation::NSString;

/// 지켜볼 WKWebView 속성. 둘 다 KVO(값이 바뀌면 알림)를 지원하는 공개 API(iOS 15+, 이 앱의 최소 버전)다.
const CAPTURE_KEYS: [&str; 2] = ["cameraCaptureState", "microphoneCaptureState"];

/// 확인 창 메서드의 모양: (웹뷰, 문구, 프레임, 답을 돌려줄 블록).
type ConfirmPanel = extern "C-unwind" fn(
    &AnyObject,
    Sel,
    *mut AnyObject,
    *mut NSString,
    *mut AnyObject,
    &Block<dyn Fn(Bool)>,
);

define_class!(
    /// 카메라·마이크 상태가 바뀔 때 KVO 알림을 받는 객체. 상태는 두지 않고 알림을 보낸 웹뷰에서 그때그때 읽는다.
    #[unsafe(super(NSObject))]
    #[name = "TadakCaptureObserver"]
    struct CaptureObserver;

    impl CaptureObserver {
        /// 상태가 바뀌면 불린다(WebKit 이 메인 스레드에서 바꾼다).
        #[unsafe(method(observeValueForKeyPath:ofObject:change:context:))]
        fn observe(
            &self,
            _key: *mut AnyObject,
            webview: *mut AnyObject,
            _change: *mut AnyObject,
            _context: *mut c_void,
        ) {
            // SAFETY: 우리가 지켜보는 객체는 메인 WKWebView 하나뿐이고, 알림이 오는 동안 살아 있다
            if let Some(webview) = unsafe { webview.as_ref() } {
                apply(webview);
            }
        }
    }
);

/// 웹뷰가 카메라나 마이크를 쓰고 있는가. 잠시 음소거된 상태(다른 앱으로 갔을 때 등)도 쓰는 것으로 본다.
pub fn capturing(webview: &AnyObject) -> bool {
    // SAFETY: 두 속성은 공개 API(iOS 15+)이고 NSInteger 열거형(0 = 없음, 1 = 켜짐, 2 = 음소거)이다
    unsafe {
        let camera: isize = msg_send![webview, cameraCaptureState];
        let microphone: isize = msg_send![webview, microphoneCaptureState];
        camera != 0 || microphone != 0
    }
}

/// 지금 상태에 맞춰 스와이프와 자동 잠금을 켜고 끈다. 카메라가 꺼지면 둘 다 평소대로 돌아간다.
fn apply(webview: &AnyObject) {
    let capturing = capturing(webview);
    // SAFETY: 모두 공개 API 이고 메인 스레드에서 불린다
    unsafe {
        let _: () = msg_send![webview, setAllowsBackForwardNavigationGestures: !capturing];
        // 화면을 만지지 않는 동안 자동으로 잠기면 iOS 가 카메라를 멈춘다
        if let Some(class) = AnyClass::get(c"UIApplication") {
            let app: Retained<AnyObject> = msg_send![class, sharedApplication];
            let _: () = msg_send![&app, setIdleTimerDisabled: capturing];
        }
    }
}

/// 메인 웹뷰에 이 파일의 규칙을 붙인다. `window.with_webview` 안(메인 스레드)에서 한 번 부른다.
///
/// # Safety
/// `wk_webview` 는 살아 있는 WKWebView 객체여야 하고, 메인 스레드에서 불러야 한다.
pub unsafe fn enable(wk_webview: *mut AnyObject) {
    // SAFETY: 부르는 쪽의 약속과 같다. KVO 등록과 UIDelegate 는 공개 API 다
    unsafe {
        let observer: Retained<CaptureObserver> = msg_send![CaptureObserver::class(), new];
        for key in CAPTURE_KEYS {
            let _: () = msg_send![
                wk_webview,
                addObserver: &*observer,
                forKeyPath: &*NSString::from_str(key),
                options: 0_usize,
                context: std::ptr::null_mut::<c_void>()
            ];
        }
        // KVO 는 관찰자를 붙잡아 두지 않는다. 메인 웹뷰는 앱이 끝날 때까지 하나뿐이라 일부러 놓아 두어(leak) 먼저 해제되지 않게 한다
        std::mem::forget(observer);
        install_confirm(wk_webview);
    }
}

/// wry 의 UI 델리게이트에 `confirm()` 메서드를 더한다. 이미 있으면(wry 가 나중에 만들면) 그쪽을 살린다.
///
/// # Safety
/// `enable` 과 같다.
unsafe fn install_confirm(wk_webview: *mut AnyObject) {
    // SAFETY: 구현의 인자·반환 타입은 형식 문자열(v=void, @=객체, :=셀렉터, @?=블록)과 같다. Imp 는 인자 없는 함수
    // 포인터라 런타임에 넘기려면 transmute 해야 한다
    unsafe {
        let delegate: Option<Retained<AnyObject>> = msg_send![wk_webview, UIDelegate];
        let Some(delegate) = delegate else { return };
        let class = delegate.class() as *const AnyClass as *mut AnyClass;
        let imp = std::mem::transmute::<ConfirmPanel, Imp>(confirm_message);
        class_addMethod(
            class,
            sel!(webView:runJavaScriptConfirmPanelWithMessage:initiatedByFrame:completionHandler:),
            imp,
            c"v@:@@@@?".as_ptr(),
        );
        // WebKit 은 델리게이트를 넣는 순간 어떤 메서드가 있는지 기억하므로, 뺐다가 다시 넣어 새 메서드를 알아보게 한다
        let _: () = msg_send![wk_webview, setUIDelegate: std::ptr::null::<AnyObject>()];
        let _: () = msg_send![wk_webview, setUIDelegate: &*delegate];
    }
}

/// WebKit 에 돌려줄 답. WebKit 은 답을 꼭 한 번 받아야 한다(안 주거나 두 번 주면 예외로 앱이 꺼진다).
///
/// 버튼 블록들이 함께 쥐고 있다가(`Rc`), 아무도 답하지 않은 채 모두 사라지면 `Drop` 이 "취소"로 답한다. `presentViewController:` 는
/// 창을 띄우지 못해도 알려 주지 않는데, 그때도 창과 버튼이 해제되면서 답이 간다.
struct Answer {
    block: RcBlock<dyn Fn(Bool)>,
    given: Cell<bool>,
}

impl Answer {
    /// 처음 한 번만 답한다.
    fn give(&self, yes: Bool) {
        if !self.given.replace(true) {
            self.block.call((yes,));
        }
    }
}

impl Drop for Answer {
    fn drop(&mut self) {
        self.give(Bool::NO);
    }
}

/// 페이지가 부른 `confirm(문구)`. 버튼을 누르면 답을 돌려주고, 창을 띄울 수 없으면 "취소"로 답한다.
extern "C-unwind" fn confirm_message(
    _this: &AnyObject,
    _cmd: Sel,
    webview: *mut AnyObject,
    message: *mut NSString,
    _frame: *mut AnyObject,
    answer: &Block<dyn Fn(Bool)>,
) {
    // 이 함수가 끝난 뒤에 답하므로 블록을 복사해 붙잡아 둔다
    let answer = Rc::new(Answer {
        block: answer.copy(),
        given: Cell::new(false),
    });
    // SAFETY: WebKit 이 넘긴 웹뷰와 문구는 이 호출 동안 살아 있고, 메인 스레드에서 불린다.
    // 띄우지 못하고 돌아오면(None) answer 가 여기서 사라지며 "취소"로 답한다
    let _ = unsafe { show_alert(webview, message, answer) };
}

/// `UIAlertController` 를 지금 맨 위 화면에 띄운다. 띄울 화면을 찾지 못하면 None 이다.
///
/// # Safety
/// `webview` 는 살아 있는 WKWebView, `message` 는 NSString 이거나 nil 이고, 메인 스레드에서 불러야 한다.
unsafe fn show_alert(
    webview: *mut AnyObject,
    message: *mut NSString,
    answer: Rc<Answer>,
) -> Option<()> {
    /// UIAlertControllerStyleAlert
    const ALERT: isize = 1;
    /// UIAlertActionStyleDefault, UIAlertActionStyleCancel
    const DEFAULT: isize = 0;
    const CANCEL: isize = 1;
    // SAFETY: 모두 UIKit 공개 API 다. 버튼 블록은 UIKit 이 복사해 두었다가 누른 버튼 하나만 한 번 부른다
    unsafe {
        let window: Option<Retained<AnyObject>> = msg_send![webview, window];
        let mut top: Option<Retained<AnyObject>> = msg_send![&window?, rootViewController];
        // 이미 떠 있는 화면(파일 선택 등)이 있으면 그 위에 띄워야 한다
        while let Some(next) = top
            .as_ref()
            .and_then(|t| -> Option<Retained<AnyObject>> { msg_send![t, presentedViewController] })
        {
            top = Some(next);
        }
        let top = top?;
        let alert: Retained<AnyObject> = msg_send![
            AnyClass::get(c"UIAlertController")?,
            alertControllerWithTitle: None::<&NSString>,
            message: message,
            preferredStyle: ALERT
        ];
        let action_class = AnyClass::get(c"UIAlertAction")?;
        for (title, style, result) in [("취소", CANCEL, Bool::NO), ("확인", DEFAULT, Bool::YES)]
        {
            let answer = Rc::clone(&answer);
            let handler = RcBlock::new(move |_action: *mut AnyObject| answer.give(result));
            let action: Retained<AnyObject> = msg_send![
                action_class,
                actionWithTitle: &*NSString::from_str(title),
                style: style,
                handler: &*handler
            ];
            let _: () = msg_send![&alert, addAction: &*action];
        }
        let _: () = msg_send![
            &top,
            presentViewController: &*alert,
            animated: true,
            completion: None::<&Block<dyn Fn()>>
        ];
    }
    Some(())
}
