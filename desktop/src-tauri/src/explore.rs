//! #55 탐색용 버리는 코드(병합하지 않는다).
//!
//! 사람이 시뮬레이터를 누르지 않아도 되도록, 페이지가 열릴 때마다 Rust가 다음 동작을 웹뷰에 넣고(eval)
//! 결과는 "보고용 주소(https://tadak.zoek.im/__probe?k=..&v=..)"로 이동해 알린다.
//! 원격 페이지는 Tauri 명령을 부를 수 없으므로(가정 5), 이동 가로채기(on_navigation)로 값을 받는 것이 유일한 통로다.
//! 보고용 이동은 항상 막으므로(false) 실제 요청은 서버에 가지 않는다.

use std::io::Write;
use std::sync::Mutex;
use std::time::Duration;

use tauri::plugin::{Builder, TauriPlugin};
use tauri::webview::PageLoadEvent;
use tauri::{Manager, Runtime, Url, Webview};
use tauri_plugin_opener::OpenerExt;

/// 시나리오 단계. 페이지 로드·보고가 올 때마다 다음 단계로 넘어간다.
static STEP: Mutex<u32> = Mutex::new(0);
/// 결과를 적을 파일 경로(앱 데이터 폴더). setup에서 정한다.
static LOG_PATH: Mutex<Option<std::path::PathBuf>> = Mutex::new(None);

/// 보고 함수. 새 페이지마다 문맥이 사라지므로 eval할 때마다 앞에 붙인다.
const R: &str = "window.__r=(k,v)=>{location.href='https://tadak.zoek.im/__probe?k='+encodeURIComponent(k)+'&v='+encodeURIComponent(typeof v==='string'?v:JSON.stringify(v));};";

/// 앱 메인 웹뷰가 머물러도 되는 주소인지. 나머지는 막고 기본 브라우저로 연다(⑧).
fn allowed(url: &Url) -> bool {
    match url.scheme() {
        "tauri" => url.host_str() == Some("localhost"),
        "https" => url.host_str() == Some("tadak.zoek.im"),
        // 탐색 전용: 헤더 확인용 로컬 서버(8765)와 닿지 않는 주소(9)
        "http" => url.host_str() == Some("localhost") && matches!(url.port(), Some(8765) | Some(9)),
        "about" => true,
        _ => false,
    }
}

/// 한 줄을 로그 파일과 stderr에 남긴다.
fn log(msg: &str) {
    eprintln!("[explore] {msg}");
    if let Some(p) = LOG_PATH.lock().unwrap().as_ref() {
        if let Ok(mut f) = std::fs::OpenOptions::new().create(true).append(true).open(p) {
            let _ = writeln!(f, "{msg}");
        }
    }
}

fn step() -> u32 {
    *STEP.lock().unwrap()
}

fn set_step(n: u32) {
    *STEP.lock().unwrap() = n;
    log(&format!("-- step {n}"));
}

/// 정책 결정 콜백 안에서 바로 eval하지 않고, 잠깐 뒤 다른 스레드에서 넣는다(재진입 피하기).
fn later<R: Runtime>(w: &Webview<R>, ms: u64, js: String) {
    let w = w.clone();
    std::thread::spawn(move || {
        std::thread::sleep(Duration::from_millis(ms));
        let _ = w.eval(format!("{R}{js}"));
    });
}

/// WKWebView의 customUserAgent를 바꾼다. None이면 기본 UA로 돌아간다(⑥).
fn set_ua<R: Runtime>(w: &Webview<R>, ua: Option<String>) {
    let _ = w.with_webview(move |pw| unsafe {
        // objc2-web-kit 0.3 은 iOS용 WKWebView 타입을 만들지 않아, 공개 API(setCustomUserAgent:)를 메시지로 직접 부른다
        let wk = &*(pw.inner() as *const objc2::runtime::AnyObject);
        let s = ua.as_deref().map(objc2_foundation::NSString::from_str);
        let arg: Option<&objc2_foundation::NSString> = s.as_deref();
        let _: () = objc2::msg_send![wk, setCustomUserAgent: arg];
    });
}

fn is_local(url: &Url) -> bool {
    url.scheme() == "tauri"
}

fn is_server(url: &Url) -> bool {
    url.scheme() == "https" && url.host_str() == Some("tadak.zoek.im")
}

/// 페이지 로드가 끝났을 때: 단계에 맞는 측정 스크립트를 넣는다.
fn on_loaded<R: Runtime>(w: &Webview<R>, url: &Url) {
    let s = step();
    if is_local(url) && s == 0 {
        later(w, 500, "__r('ua_config', navigator.userAgent)".into());
    } else if is_local(url) && s == 1 {
        later(w, 500, "__r('ua_default', navigator.userAgent)".into());
    } else if url.port() == Some(8765) {
        later(w, 500, "__r('ua_echo_page', navigator.userAgent)".into());
    } else if is_server(url) && url.path() == "/login" && s == 3 {
        later(w, 800, "__r('login1', {href:location.href, title:document.title, cookie:document.cookie, ua:navigator.userAgent})".into());
    } else if is_local(url) && s == 4 {
        // 앱 첫 화면이 다시 그려졌는지: 2초 뒤 카드 수를 센다
        later(w, 2500, "__r('back_local', {href:location.href, cards:document.querySelectorAll('[data-recorded-id],[data-live-id]').length})".into());
    } else if is_server(url) && url.path() == "/login" && s == 5 {
        later(w, 800, "__r('login2', {cookie:document.cookie})".into());
    } else if is_server(url) && s == 8 {
        later(w, 800, "__r('page404', {href:location.href, title:document.title, body:document.body.innerText.slice(0,160)})".into());
    } else if is_local(url) && s == 9 {
        set_step(10);
        later(w, 500, "location.href='http://localhost:9/'; setTimeout(()=>__r('after_unreachable', location.href), 4000)".into());
        // 웹뷰가 오류 화면으로 바뀌어 스크립트가 사라지면 보고가 안 온다. 그때 앱(Rust)이 구해 낼 수 있는지 본다
        let w2 = w.clone();
        std::thread::spawn(move || {
            std::thread::sleep(Duration::from_secs(9));
            if step() == 10 {
                log("no report after unreachable → Rust eval rescue");
                set_step(11);
                let _ = w2.eval("location.href='tauri://localhost/?via=rescue'");
            }
        });
    } else if is_local(url) && s == 11 {
        log(&format!("rescued/returned at {url}"));
        set_step(12);
        log("DONE");
    }
}

/// 보고용 이동을 받았을 때: 값을 적고 다음 동작을 넣는다.
fn on_report<R: Runtime>(w: &Webview<R>, k: &str, v: &str) {
    log(&format!("REPORT {k} = {v}"));
    match k {
        "ua_config" => {
            set_ua(w, None);
            set_step(1);
            later(w, 300, "location.reload()".into());
        }
        "ua_default" => {
            set_ua(w, Some(format!("{v} TadakLiveApp (ios)")));
            set_step(2);
            later(w, 300, "location.href='http://localhost:8765/echo'".into());
        }
        "ua_echo_page" => {
            set_step(3);
            later(w, 300, "location.href='https://tadak.zoek.im/login'".into());
        }
        "login1" => {
            set_step(4);
            // ② 원격 → 앱 로컬 주소 직접 이동. 3초 안에 안 바뀌면 실패 보고 후 history.back()
            // 서버 막대와 같은 모양: <a href="tauri://localhost/"> 링크를 만들어 누른다(location 대입이 아니라 링크 활성화)
            later(w, 300, "const b=document.createElement('a');b.href='tauri://localhost/?via=anchor';b.textContent='앱 목록으로';document.body.prepend(b);b.click(); setTimeout(()=>__r('direct_failed', location.href), 3000)".into());
        }
        "direct_failed" => later(w, 300, "history.back()".into()),
        "back_local" => {
            set_step(5);
            later(w, 300, "location.href='https://tadak.zoek.im/login'".into());
        }
        "login2" => {
            set_step(6);
            // ⑧ 다른 도메인으로 이동 시도
            later(w, 300, "location.href='https://example.com/'; setTimeout(()=>__r('after_external', location.href), 2500)".into());
        }
        "after_external" => {
            set_step(7);
            // target=_blank 링크는 새 창을 만들려 하므로 이동 콜백을 거치는지 따로 본다.
            // 앞 단계에서 Safari가 앞으로 나와 앱이 백그라운드가 되므로, 앱을 다시 앞으로 올릴 시간을 5초 준다
            later(w, 5000, "const a=document.createElement('a');a.href='https://example.org/';a.target='_blank';document.body.appendChild(a);a.click(); setTimeout(()=>__r('after_blank', location.href), 2500)".into());
        }
        "after_blank" => {
            set_step(8);
            later(w, 300, "location.href='https://tadak.zoek.im/this-page-does-not-exist-55'".into());
        }
        "page404" => {
            set_step(9);
            later(w, 300, "location.href='tauri://localhost/?via=404'".into());
        }
        "after_unreachable" => {
            set_step(11);
            log("page script survived unreachable nav; returning");
            later(w, 300, "location.href='tauri://localhost/?via=after-unreachable'".into());
        }
        _ => {}
    }
}

/// 탐색 플러그인. 모든 이동과 페이지 로드를 적고, 시나리오를 진행한다.
pub fn init<R: Runtime>() -> TauriPlugin<R> {
    Builder::new("explore")
        .setup(|app, _| {
            let dir = app.path().app_data_dir()?;
            std::fs::create_dir_all(&dir)?;
            let p = dir.join("explore.log");
            let _ = std::fs::remove_file(&p);
            *LOG_PATH.lock().unwrap() = Some(p);
            log("start");
            Ok(())
        })
        .on_navigation(|w, url| {
            if is_server(url) && url.path() == "/__probe" {
                let q: std::collections::HashMap<_, _> = url.query_pairs().into_owned().collect();
                on_report(w, q.get("k").map(String::as_str).unwrap_or(""), q.get("v").map(String::as_str).unwrap_or(""));
                return false;
            }
            let ok = allowed(url);
            log(&format!("NAV {} {url}", if ok { "allow" } else { "BLOCK→browser" }));
            if !ok {
                let _ = w.opener().open_url(url.as_str(), None::<&str>);
            }
            ok
        })
        .on_page_load(|w, payload| {
            let ev = match payload.event() {
                PageLoadEvent::Started => "started",
                PageLoadEvent::Finished => "finished",
            };
            log(&format!("LOAD {ev} {}", payload.url()));
            if matches!(payload.event(), PageLoadEvent::Finished) {
                on_loaded(w, payload.url());
            }
        })
        .build()
}
