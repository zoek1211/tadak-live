//! macOS 웹뷰에 확인 창을 붙인다: 페이지의 `beforeunload`(방송 중에 불 피우기 화면을 떠날 때, #117)와 `confirm()`.
//!
//! WKWebView 는 두 창을 스스로 띄우지 않고 UI 델리게이트에 맡기는데, wry 의 델리게이트에는 그 메서드가 없다. 없으면
//! `beforeunload` 는 묻지 않고 떠나고 `confirm()` 은 늘 취소가 된다. Windows(WebView2)는 두 창을 기본으로 띄워 할 일이 없다.
//!
//! 떠나도 되는지는 페이지가 정하고 앱은 창만 띄우므로, 원격 페이지에 Tauri 권한을 줄 필요가 없다. 뒤로 가기·스와이프·링크·새로 고침이
//! 모두 WebKit 의 같은 길을 지난다.
use block2::Block;
use objc2::ffi::class_addMethod;
use objc2::rc::Retained;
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
    // 엔터를 눌러도 방송이 끝나지 않게 "머무르기"를 첫(기본) 버튼으로 둔다
    let stay = ask(
        "이 화면을 떠날까요?",
        "방송 중이에요. 떠나면 방송이 끝나고 이어서 할 수 없어요.",
        ["머무르기", "떠나기"],
    );
    answer.call((Bool::new(!stay),));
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
