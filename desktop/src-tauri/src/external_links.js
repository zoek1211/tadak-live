// 메인 웹뷰(휴대폰·데스크톱)의 모든 페이지(원격 웹 화면 포함)에 앱이 넣는 초기화 스크립트. 테스트: desktop/test/external-links.test.ts
//
// 사용자가 실제로 누른 "앱 밖으로 나가는" 이동을 "tadak-external:<encodeURIComponent(주소)>" 이동으로 바꾼다.
// Rust 이동 규칙(nav_policy.rs)은 이 형식만 브라우저로 열고, 감싸지 않은 다른 출처 이동(iframe·스크립트·리다이렉트)은 막는다.
// iOS 는 iframe 이동도 같은 규칙을 거쳐 메인 프레임의 사용자 클릭과 구분할 수 없기 때문이다(누르지 않은 Safari 가 뜨지 않게).
// 원격 페이지에 Tauri 권한(IPC)을 주지 않고 해결하려는 우회로다(스펙 가정 5·6). 감싸는 형식은 test/external-links.json 표와 맞춘다.
//
// 바꾸는 것:
// - target="_blank" 링크와 window.open: iOS·Android 웹뷰는 새 창 요청을 처리하지 않아 원래 아무 일도 없다.
//   서버의 데스크톱 전용 링크("브라우저로 열기", "브라우저에서 장작 넣기")도 이 길로 브라우저에 닿는다
// - 지금 페이지와 출처가 다른 http(s) 링크, mailto 링크
// 바꾸지 않는 것: 같은 출처 링크, 앱 로컬 화면(tauri://localhost, http://tauri.localhost)으로 돌아가는 링크
(function (window, document) {
  if (window.__tadakExternalLinks) return; // 같은 페이지에 두 번 들어가도 한 번만
  window.__tadakExternalLinks = true;

  var LOCAL_HOST = "tauri.localhost"; // Windows·Android 앱 로컬 화면(macOS·iOS 는 tauri: 스킴이라 아래 스킴 검사에서 걸러진다)

  // 브라우저로 넘기는 이동은 Rust 가 취소하므로 화면을 떠나는 것이 아니다. 하지만 WebView2 는 취소되기 전에 beforeunload 를
  // 먼저 보내서, 방송 중(live/new.html)이면 떠날지 묻게 된다. 이 스크립트가 페이지보다 먼저 처리기를 달아 그때만 막는다
  var openingExternal = false;
  window.addEventListener(
    "beforeunload",
    function (event) {
      if (openingExternal) event.stopImmediatePropagation();
    },
    true
  );

  function openExternal(href) {
    try {
      var absolute = new URL(href, window.location.href).href;
      openingExternal = true;
      window.setTimeout(function () {
        openingExternal = false; // 이동은 바로 시작된다. 그 뒤에 진짜로 떠날 때는 다시 묻는다
      }, 500);
      window.location.href = "tadak-external:" + encodeURIComponent(absolute);
    } catch (e) {
      // 주소가 아니면 아무것도 하지 않는다(새 창 요청이 원래 그랬듯)
    }
  }

  /** 웹뷰 안에서 열면 안 되고 브라우저로 넘길 링크인가. */
  function leavesApp(link) {
    if (link.target === "_blank") return true;
    var url;
    try {
      url = new URL(link.href, window.location.href);
    } catch (e) {
      return false;
    }
    if (url.protocol === "mailto:") return true;
    if (url.protocol !== "http:" && url.protocol !== "https:") return false;
    if (url.hostname === LOCAL_HOST) return false;
    return url.origin !== new URL(window.location.href).origin;
  }

  // 캡처 단계에서 받는다: 링크 안의 요소를 눌러도 잡히고, 페이지 스크립트보다 먼저 본다
  document.addEventListener(
    "click",
    function (event) {
      var target = event.target;
      var link = target && target.closest ? target.closest("a[href]") : null;
      if (!link || !leavesApp(link)) return;
      event.preventDefault();
      openExternal(link.href);
    },
    true
  );

  window.open = function (url) {
    if (url) openExternal(String(url));
    return null; // 새 창 객체는 없다
  };
})(window, document);
