//! macOS 웹뷰에 확인 창을 붙인다: 페이지의 `beforeunload`(방송 중에 불 피우기 화면을 떠날 때, #117)와 `confirm()`.
//!
//! WKWebView 는 두 창을 스스로 띄우지 않고 UI 델리게이트에 맡기는데, wry 의 델리게이트에는 그 메서드가 없다. 없으면
//! `beforeunload` 는 묻지 않고 떠나고 `confirm()` 은 늘 취소가 된다. Windows(WebView2)는 두 창을 기본으로 띄워 할 일이 없다.
//!
//! 떠나도 되는지는 페이지가 정하고 앱은 창만 띄우므로, 원격 페이지에 Tauri 권한을 줄 필요가 없다. 같은 사이트 안에서는 뒤로 가기·
//! 스와이프·링크·새로 고침이 모두 WebKit 의 같은 길을 지난다.
//!
//! 다른 사이트(서버 → 앱 목록 `tauri://localhost`)로 갈 때는 WebKit 이 화면 프로세스를 바꾸면서 위의 `beforeunload` 창을 부르지
//! 않는다(#195). 그 이동은 이동 규칙(main_window.rs)이 `may_leave` 로 먼저 물어, 방송 중이면 멈추고 앱이 직접 창을 띄운다.
use std::cell::{Cell, RefCell};

use block2::{Block, RcBlock};
use objc2::ffi::class_addMethod;
use objc2::rc::{Retained, Weak};
use objc2::runtime::{AnyClass, AnyObject, Bool, Imp, Sel};
use objc2::{msg_send, sel};
use objc2_foundation::NSString;

/// 확인 메서드 둘의 모양: (웹뷰, 문구, 프레임, 답을 돌려줄 블록).
type ConfirmPanel = extern "C-unwind" fn(
    &AnyObject,
    Sel,
    *mut AnyObject,
    *mut NSString,
    *mut AnyObject,
    &Block<dyn Fn(Bool)>,
);

/// 다른 사이트로 떠나는 이동을 묻는 상태.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
enum Leave {
    /// 묻고 있지 않다.
    Idle,
    /// 이동을 멈추고 페이지나 사용자의 답을 기다린다.
    Asking,
    /// 떠나기로 정해져 다시 보낸 이동이다. 한 번만 그냥 보낸다.
    Approved,
}

// WKWebView 는 메인 스레드에서만 쓸 수 있고 이동 규칙도 메인 스레드에서 불리므로, 잠금 없이 스레드 지역 변수에 둔다
thread_local! {
    /// 메인 웹뷰. 창을 닫은 뒤 웹뷰(와 카메라)를 붙잡아 두지 않게 약한 참조로 둔다.
    static WEBVIEW: RefCell<Weak<AnyObject>> = RefCell::new(Weak::default());
    static LEAVE: Cell<Leave> = const { Cell::new(Leave::Idle) };
}

/// 이동 하나를 어떻게 할지(순수 함수).
#[derive(Debug, PartialEq, Eq)]
enum Step {
    Go,
    Ask,
    Stop,
}

/// 카메라나 마이크가 켜진 화면에서 다른 사이트로 떠날 때만 멈추고 묻는다. 같은 호스트면 WebKit 이 `beforeunload` 로 묻는다.
fn step(leave: Leave, capturing: bool, from_host: Option<&str>, to_host: Option<&str>) -> Step {
    match leave {
        Leave::Approved => Step::Go,
        _ if !capturing || from_host == to_host => Step::Go,
        // 막대를 두 번 눌러도 답하기 전에 나가지 않게 한다
        Leave::Asking => Step::Stop,
        Leave::Idle => Step::Ask,
    }
}

/// 메인 웹뷰가 `url` 로 이동해도 되는가. 방송 중일 수 있으면 false 로 멈추고, 답을 받은 뒤 이동을 다시 보낸다.
///
/// 이동 규칙은 바로 답해야 하는데 페이지에는 비동기로만 물을 수 있다. 그래서 바로 알 수 있는 카메라·마이크 상태로 먼저 거르고,
/// 켜져 있을 때만 멈춘 뒤 정말 방송 중인지(미리보기가 아닌지) 페이지의 `tadakOnAir` 에 묻는다.
pub fn may_leave(url: &url::Url) -> bool {
    let Some(webview) = WEBVIEW.with_borrow(Weak::load) else {
        return true;
    };
    let leave = LEAVE.get();
    match step(
        leave,
        capturing(&webview),
        current_host(&webview).as_deref(),
        url.host_str(),
    ) {
        Step::Go => {
            if leave == Leave::Approved {
                LEAVE.set(Leave::Idle);
            }
            true
        }
        Step::Stop => false,
        Step::Ask => {
            LEAVE.set(Leave::Asking);
            ask_page(&webview, url.to_string());
            false
        }
    }
}

/// 웹뷰가 카메라나 마이크를 쓰고 있는가. 잠시 음소거된 상태도 쓰는 것으로 본다.
fn capturing(webview: &AnyObject) -> bool {
    // SAFETY: 두 속성은 공개 API(macOS 12+)이고 NSInteger 열거형(0 = 없음)이다. 없는 macOS 11 에서는 부르지 않는다
    unsafe {
        let supported: bool = msg_send![webview, respondsToSelector: sel!(cameraCaptureState)];
        if !supported {
            return false;
        }
        let camera: isize = msg_send![webview, cameraCaptureState];
        let microphone: isize = msg_send![webview, microphoneCaptureState];
        camera != 0 || microphone != 0
    }
}

/// 지금 보는 화면의 호스트 이름.
fn current_host(webview: &AnyObject) -> Option<String> {
    // SAFETY: WKWebView.URL 과 NSURL.host 는 공개 API 이고 둘 다 nil 일 수 있다
    unsafe {
        let url: Option<Retained<AnyObject>> = msg_send![webview, URL];
        let host: Option<Retained<NSString>> = msg_send![&url?, host];
        host.map(|host| host.to_string())
    }
}

/// 페이지에 방송 중인지 묻고, 방송 중이면 사용자에게도 물은 뒤 떠나기로 정해지면 이동을 다시 보낸다.
fn ask_page(webview: &AnyObject, target: String) {
    // 고정 문자열이다. 방송 화면이 아니거나 오류가 나면 "yes" 가 오지 않아 묻지 않고 보낸다
    let script = NSString::from_str(
        "typeof window.tadakOnAir === 'function' && window.tadakOnAir() ? 'yes' : 'no'",
    );
    let answered = RcBlock::new(move |answer: *mut AnyObject, _error: *mut AnyObject| {
        // SAFETY: 위 스크립트의 결과는 글자(NSString)이거나, 실패하면 nil 이다
        let on_air =
            unsafe { answer.cast::<NSString>().as_ref() }.is_some_and(|a| a.to_string() == "yes");
        if on_air && stays() {
            LEAVE.set(Leave::Idle);
            return;
        }
        // 다시 보내지 못하면 다음 이동에서 새로 묻도록 먼저 되돌려 둔다
        LEAVE.set(Leave::Idle);
        if let Some(webview) = WEBVIEW.with_borrow(Weak::load) {
            go(&webview, &target);
        }
    });
    // SAFETY: 공개 API 이고, WebKit 은 완료 블록을 복사해 두었다가 메인 스레드에서 한 번 부른다
    unsafe {
        let _: () = msg_send![webview, evaluateJavaScript: &*script, completionHandler: &*answered];
    }
}

/// 멈췄던 이동을 묻지 않고 다시 보낸다.
fn go(webview: &AnyObject, target: &str) {
    let (Some(url_class), Some(request_class)) =
        (AnyClass::get(c"NSURL"), AnyClass::get(c"NSURLRequest"))
    else {
        return;
    };
    // SAFETY: 모두 공개 API 다. 주소는 이동 규칙이 이미 허용한 것이다
    unsafe {
        let url: Option<Retained<AnyObject>> =
            msg_send![url_class, URLWithString: &*NSString::from_str(target)];
        let Some(url) = url else { return };
        let request: Retained<AnyObject> = msg_send![request_class, requestWithURL: &*url];
        LEAVE.set(Leave::Approved);
        let _: Option<Retained<AnyObject>> = msg_send![webview, loadRequest: &*request];
    }
}

/// 웹뷰의 UI 델리게이트(wry 의 클래스)에 확인 창 메서드를 더한다. 이미 있으면(wry 가 나중에 만들면) 그쪽을 살린다.
///
/// `_webView:runBeforeUnloadConfirmPanel…` 은 WebKit 의 비공개 델리게이트 메서드다. macOS 에는 같은 일을 하는 공개 API 가 없다.
/// 메서드를 부르는 것이 아니라 WebKit 이 찾으면 부르게 두는 것이라, 이름이 사라져도 앱이 죽지 않고 전처럼 묻지 않을 뿐이다.
/// 데스크톱 앱은 App Store 로 배포하지 않아 비공개 API 심사와 상관없다. iOS 에는 넣지 않는다.
pub fn install(window: &tauri::WebviewWindow) -> tauri::Result<()> {
    window.with_webview(|webview| {
        let wk_webview = webview.inner() as *mut AnyObject;
        // SAFETY: with_webview 는 살아 있는 WKWebView 를 메인 스레드에서 넘겨준다. 두 구현의 인자·반환 타입은 형식 문자열
        // (v=void, @=객체, :=셀렉터, @?=블록)과 같다. Imp 는 인자 없는 함수 포인터라 넘기려면 transmute 해야 한다
        unsafe {
            let delegate: Option<Retained<AnyObject>> = msg_send![wk_webview, UIDelegate];
            let Some(delegate) = delegate else { return };
            let class = delegate.class() as *const AnyClass as *mut AnyClass;
            let methods: [(Sel, ConfirmPanel); 2] = [
                (
                    sel!(_webView:runBeforeUnloadConfirmPanelWithMessage:initiatedByFrame:completionHandler:),
                    confirm_leave,
                ),
                (
                    sel!(webView:runJavaScriptConfirmPanelWithMessage:initiatedByFrame:completionHandler:),
                    confirm_message,
                ),
            ];
            for (selector, method) in methods {
                let imp = std::mem::transmute::<ConfirmPanel, Imp>(method);
                class_addMethod(class, selector, imp, c"v@:@@@@?".as_ptr());
            }
            // WebKit 은 델리게이트를 넣는 순간 어떤 메서드가 있는지 기억하므로, 뺐다가 다시 넣어 새 메서드를 알아보게 한다
            let _: () = msg_send![wk_webview, setUIDelegate: std::ptr::null::<AnyObject>()];
            let _: () = msg_send![wk_webview, setUIDelegate: &*delegate];
            if let Some(webview) = Retained::retain(wk_webview) {
                WEBVIEW.set(Weak::from_retained(&webview));
            }
        }
    })
}

/// `beforeunload` 를 막은 페이지를 떠날 때. WebKit 이 주는 문구는 쓰지 않는다: 지금 이렇게 묻는 화면은 방송 화면뿐이다.
extern "C-unwind" fn confirm_leave(
    _this: &AnyObject,
    _cmd: Sel,
    _webview: *mut AnyObject,
    _message: *mut NSString,
    _frame: *mut AnyObject,
    answer: &Block<dyn Fn(Bool)>,
) {
    answer.call((Bool::new(!stays()),));
}

/// 방송 화면을 떠날지 묻고, 머무르기로 했는지 돌려준다.
fn stays() -> bool {
    // 엔터를 눌러도 방송이 끝나지 않게 "머무르기"를 첫(기본) 버튼으로 둔다
    ask(
        "이 화면을 떠날까요?",
        "방송 중이에요. 떠나면 방송이 끝나고 이어서 할 수 없어요.",
        ["머무르기", "떠나기"],
    )
}

/// 페이지가 부른 `confirm(문구)`.
extern "C-unwind" fn confirm_message(
    _this: &AnyObject,
    _cmd: Sel,
    _webview: *mut AnyObject,
    message: *mut NSString,
    _frame: *mut AnyObject,
    answer: &Block<dyn Fn(Bool)>,
) {
    // SAFETY: WebKit 이 넘긴 문구는 이 호출 동안 살아 있다. nil 이면 빈 문구로 본다
    let message = unsafe { message.as_ref() }.map_or_else(String::new, ToString::to_string);
    answer.call((Bool::new(ask(&message, "", ["확인", "취소"])),));
}

/// 버튼 두 개짜리 알림 창을 띄우고 첫 버튼을 눌렀는지 돌려준다. 답할 때까지 기다린다.
fn ask(title: &str, detail: &str, buttons: [&str; 2]) -> bool {
    /// NSAlertFirstButtonReturn
    const FIRST_BUTTON: isize = 1000;
    let Some(class) = AnyClass::get(c"NSAlert") else {
        return false;
    };
    // SAFETY: 모두 NSAlert 공개 API 이고, WebKit 은 델리게이트를 메인 스레드에서 부른다
    unsafe {
        let alert: Retained<AnyObject> = msg_send![class, new];
        let _: () = msg_send![&alert, setMessageText: &*NSString::from_str(title)];
        let _: () = msg_send![&alert, setInformativeText: &*NSString::from_str(detail)];
        for button in buttons {
            let _: Retained<AnyObject> =
                msg_send![&alert, addButtonWithTitle: &*NSString::from_str(button)];
        }
        let clicked: isize = msg_send![&alert, runModal];
        clicked == FIRST_BUTTON
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    const SERVER: Option<&str> = Some("tadak.zoek.im");
    const APP: Option<&str> = Some("localhost");

    /// 카메라를 켠 채 앱 목록으로 가면 멈추고 묻는다(#195).
    #[test]
    fn asks_when_leaving_for_another_site_while_capturing() {
        assert_eq!(step(Leave::Idle, true, SERVER, APP), Step::Ask);
    }

    /// 카메라를 쓰지 않는 화면의 이동은 늦추지 않는다.
    #[test]
    fn goes_when_not_capturing() {
        assert_eq!(step(Leave::Idle, false, SERVER, APP), Step::Go);
    }

    /// 같은 사이트 안에서는 WebKit 이 `beforeunload` 로 묻는다. 여기서도 물으면 두 번 묻게 된다.
    #[test]
    fn leaves_same_site_to_webkit() {
        assert_eq!(step(Leave::Idle, true, SERVER, SERVER), Step::Go);
    }

    /// 답하기 전에 또 누르면 멈춰 있고, 떠나기로 정한 이동은 다시 묻지 않는다.
    #[test]
    fn stops_while_asking_and_goes_once_approved() {
        assert_eq!(step(Leave::Asking, true, SERVER, APP), Step::Stop);
        assert_eq!(step(Leave::Approved, true, SERVER, APP), Step::Go);
    }
}
