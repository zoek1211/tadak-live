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
use std::cell::RefCell;

use block2::{Block, RcBlock};
use objc2::ffi::class_addMethod;
use objc2::rc::{Retained, Weak};
use objc2::runtime::{AnyClass, AnyObject, Bool, Imp, Sel};
use objc2::{msg_send, sel};
use objc2_foundation::NSString;
use url::Url;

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
#[derive(Clone, Debug, Default, PartialEq, Eq)]
enum Leave {
    /// 묻고 있지 않다.
    #[default]
    Idle,
    /// 이동을 멈추고 페이지나 사용자의 답을 기다린다.
    Asking,
    /// 이 주소로 떠나기로 정해져 다시 보냈다. 한 번만 그냥 보낸다.
    Approved(Url),
}

// WKWebView 는 메인 스레드에서만 쓸 수 있고 이동 규칙도 메인 스레드에서 불리므로, 잠금 없이 스레드 지역 변수에 둔다
thread_local! {
    /// 메인 웹뷰. 창을 닫은 뒤 웹뷰(와 카메라)를 붙잡아 두지 않게 약한 참조로 둔다.
    static WEBVIEW: RefCell<Weak<AnyObject>> = RefCell::new(Weak::default());
    static LEAVE: RefCell<Leave> = const { RefCell::new(Leave::Idle) };
}

/// 이동 하나를 어떻게 할지.
#[derive(Debug, PartialEq, Eq)]
enum Step {
    Go,
    Ask,
    Stop,
}

/// 카메라나 마이크가 켜진 화면에서 다른 사이트로 떠날 때만 멈추고 묻는다. 할 일과 다음 상태를 돌려주는 순수 함수다.
/// 같은 호스트로 갈 때는 WebKit 이 `beforeunload` 로 묻는다.
fn step(leave: Leave, capturing: bool, from_host: Option<&str>, to: &Url) -> (Step, Leave) {
    if matches!(&leave, Leave::Approved(url) if url == to) {
        return (Step::Go, Leave::Idle);
    }
    // about:·blob: 처럼 호스트가 없는 주소는 화면을 떠나는 이동이 아니다(빈 iframe 등. wry 는 iframe 이동도 이 규칙에 넘긴다)
    let leaves_site = to.host_str().is_some() && to.host_str() != from_host;
    match leave {
        leave if !capturing || !leaves_site => (Step::Go, leave),
        // 막대를 두 번 눌러도 답하기 전에 나가지 않게 한다
        Leave::Asking => (Step::Stop, Leave::Asking),
        // 허락한 주소가 아닌 곳으로 가려 하면 새로 묻는다
        Leave::Idle | Leave::Approved(_) => (Step::Ask, Leave::Asking),
    }
}

/// 답을 받은 뒤의 상태. 머무르면 다음에 다시 묻도록 처음으로 돌아간다.
fn answered(stay: bool, target: &Url) -> Leave {
    if stay {
        Leave::Idle
    } else {
        Leave::Approved(target.clone())
    }
}

/// 메인 웹뷰가 `url` 로 이동해도 되는가. 방송 중일 수 있으면 false 로 멈추고, 답을 받은 뒤 이동을 다시 보낸다.
///
/// 이동 규칙은 바로 답해야 하는데 페이지에는 비동기로만 물을 수 있다. 그래서 바로 알 수 있는 카메라·마이크 상태로 먼저 거르고,
/// 켜져 있을 때만 멈춘 뒤 정말 방송 중인지(미리보기가 아닌지) 페이지의 `tadakOnAir` 에 묻는다.
pub fn may_leave(url: &Url) -> bool {
    let Some(webview) = WEBVIEW.with_borrow(Weak::load) else {
        return true;
    };
    let (step, next) = step(
        LEAVE.take(),
        capturing(&webview),
        url_of(&webview).as_ref().and_then(Url::host_str),
        url,
    );
    LEAVE.set(next);
    if step == Step::Ask {
        ask_later(url.clone());
    }
    step == Step::Go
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

/// 이동을 멈춘다는 답이 WebKit 에 전해진 다음 차례에 묻는다.
///
/// 뒤로 가기를 멈추면 WebKit 의 방문 기록이 잠깐 이미 돌아간 것으로 되어 있다. 답을 먼저 전해야 `go` 가 바른 기록을 본다.
fn ask_later(target: Url) {
    let ask = RcBlock::new(move || match WEBVIEW.with_borrow(Weak::load) {
        Some(webview) => ask_page(&webview, target.clone()),
        None => LEAVE.set(Leave::Idle),
    });
    let class = AnyClass::get(c"NSOperationQueue").expect("Foundation 은 앱에 늘 있다");
    // SAFETY: 공개 API 이고, 큐가 블록을 복사해 두었다가 메인 스레드에서 한 번 부른다
    unsafe {
        let queue: Retained<AnyObject> = msg_send![class, mainQueue];
        let _: () = msg_send![&queue, addOperationWithBlock: &*ask];
    }
}

/// 페이지에 방송 중인지 묻고, 방송 중이면 사용자에게도 물은 뒤 떠나기로 정해지면 이동을 다시 보낸다.
fn ask_page(webview: &AnyObject, target: Url) {
    // 고정 문자열이다. 방송 화면이 아니거나 오류가 나면 "yes" 가 오지 않아 묻지 않고 보낸다
    let script = NSString::from_str(
        "typeof window.tadakOnAir === 'function' && window.tadakOnAir() ? 'yes' : 'no'",
    );
    let on_answer = RcBlock::new(move |answer: *mut AnyObject, _error: *mut AnyObject| {
        // SAFETY: 위 스크립트의 결과는 글자(NSString)이거나, 실패하면 nil 이다
        let on_air =
            unsafe { answer.cast::<NSString>().as_ref() }.is_some_and(|a| a.to_string() == "yes");
        let next = answered(on_air && stays(), &target);
        let leaving = next != Leave::Idle;
        LEAVE.set(next);
        if let Some(webview) = WEBVIEW.with_borrow(Weak::load).filter(|_| leaving) {
            go(&webview, &target);
        }
    });
    // SAFETY: 공개 API 이고, WebKit 은 완료 블록을 복사해 두었다가 메인 스레드에서 한 번 부른다
    unsafe {
        let _: () =
            msg_send![webview, evaluateJavaScript: &*script, completionHandler: &*on_answer];
    }
}

/// 멈췄던 이동을 다시 보낸다.
///
/// 이동 규칙은 주소만 받아 멈춘 것이 링크였는지 뒤로 가기였는지 모른다. 방문 기록의 바로 뒤 칸이 같은 주소면 뒤로 가기로 본다.
/// 새 이동으로 보내면 목록에서 한 번 더 뒤로 갈 때 방송 화면이 다시 열려 카메라가 켜진다. 막대를 누른 경우도 뒤로 가게 되지만
/// 도착하는 화면은 같다.
fn go(webview: &AnyObject, target: &Url) {
    // SAFETY: 모두 공개 API 다. 주소는 이동 규칙이 이미 허용한 것이다
    unsafe {
        let history: Retained<AnyObject> = msg_send![webview, backForwardList];
        let back: Option<Retained<AnyObject>> = msg_send![&history, backItem];
        if back.as_deref().and_then(url_of).as_ref() == Some(target) {
            let _: Option<Retained<AnyObject>> = msg_send![webview, goBack];
            return;
        }
        let url_class = AnyClass::get(c"NSURL").expect("Foundation 은 앱에 늘 있다");
        let request_class = AnyClass::get(c"NSURLRequest").expect("Foundation 은 앱에 늘 있다");
        let url: Option<Retained<AnyObject>> =
            msg_send![url_class, URLWithString: &*NSString::from_str(target.as_str())];
        let Some(url) = url else { return };
        let request: Retained<AnyObject> = msg_send![request_class, requestWithURL: &*url];
        let _: Option<Retained<AnyObject>> = msg_send![webview, loadRequest: &*request];
    }
}

/// `URL` 속성이 있는 WebKit 객체(웹뷰, 방문 기록 한 칸)의 주소.
fn url_of(object: &AnyObject) -> Option<Url> {
    // SAFETY: WKWebView.URL·WKBackForwardListItem.URL 과 NSURL.absoluteString 은 공개 API 이고 nil 일 수 있다
    let text: Option<Retained<NSString>> = unsafe {
        let url: Option<Retained<AnyObject>> = msg_send![object, URL];
        msg_send![&url?, absoluteString]
    };
    Url::parse(&text?.to_string()).ok()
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

    fn url(text: &str) -> Url {
        Url::parse(text).unwrap()
    }

    /// 앱 목록의 주소.
    fn list() -> Url {
        url("tauri://localhost/")
    }

    /// 카메라를 쓰지 않는 화면의 이동은 늦추지 않는다.
    #[test]
    fn goes_when_not_capturing() {
        let result = step(Leave::Idle, false, SERVER, &list());
        assert_eq!(result, (Step::Go, Leave::Idle));
    }

    /// 같은 사이트 안에서는 WebKit 이 `beforeunload` 로 묻는다. 여기서도 물으면 두 번 묻게 된다.
    #[test]
    fn leaves_same_site_to_webkit() {
        let same = url("https://tadak.zoek.im/broadcasts");
        assert_eq!(
            step(Leave::Idle, true, SERVER, &same),
            (Step::Go, Leave::Idle)
        );
    }

    /// 빈 iframe 이 열린다고 방송 화면을 떠나는 것으로 보지 않는다.
    #[test]
    fn ignores_addresses_without_a_host() {
        for text in ["about:blank", "blob:https://tadak.zoek.im/1"] {
            let result = step(Leave::Idle, true, SERVER, &url(text));
            assert_eq!(result, (Step::Go, Leave::Idle), "{text}");
        }
    }

    /// 앱 목록으로 가면 묻고(#195), 답하기 전에 또 누르면 멈춰 있고, 머무르면 다음에 다시 묻는다.
    #[test]
    fn asks_again_after_staying() {
        let (first, leave) = step(Leave::Idle, true, SERVER, &list());
        assert_eq!(first, Step::Ask);
        let (second, leave) = step(leave, true, SERVER, &list());
        assert_eq!((second, leave), (Step::Stop, Leave::Asking));

        let leave = answered(true, &list());
        assert_eq!(step(leave, true, SERVER, &list()).0, Step::Ask);
    }

    /// 떠나기로 하면 다시 보낸 이동을 한 번만 보내고, 다음 방송에서는 다시 묻는다.
    #[test]
    fn goes_once_after_leaving() {
        let leave = answered(false, &list());
        let (first, leave) = step(leave, true, SERVER, &list());
        assert_eq!(first, Step::Go);
        assert_eq!(step(leave, true, SERVER, &list()).0, Step::Ask);
    }

    /// 허락은 그 주소에만 쓴다.
    #[test]
    fn approval_is_only_for_its_address() {
        let leave = answered(false, &list());
        let other = url("tauri://localhost/other");
        assert_eq!(step(leave, true, SERVER, &other).0, Step::Ask);
    }
}
