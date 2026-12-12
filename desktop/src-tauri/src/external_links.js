// 모바일 메인 웹뷰의 모든 페이지(원격 웹 화면 포함)에 앱이 넣는 초기화 스크립트.
// iOS·Android 웹뷰는 새 창 요청(target="_blank" 링크, window.open)을 처리하지 않아 눌러도 아무 일이 없다.
// 그래서 그 요청을 "tadak-external:<주소>" 이동으로 바꾼다. Rust 의 이동 규칙(nav_policy.rs)이 이 이동을 취소하고
// 안의 주소를 기본 브라우저로 연다. 원격 페이지에 Tauri 권한(IPC)을 주지 않고 해결하려는 우회로다(스펙 가정 5·6).
(function () {
  if (window.__tadakExternalLinks) return; // 같은 페이지에 두 번 들어가도 한 번만
  window.__tadakExternalLinks = true;

  function openExternal(href) {
    try {
      var absolute = new URL(href, window.location.href).href;
      window.location.href = "tadak-external:" + encodeURIComponent(absolute);
    } catch (e) {
      // 주소가 아니면 아무것도 하지 않는다(새 창 요청이 원래 그랬듯)
    }
  }

  // 캡처 단계에서 받는다: 링크 안의 요소를 눌러도 잡히고, 페이지 스크립트보다 먼저 본다
  document.addEventListener(
    "click",
    function (event) {
      var target = event.target;
      var link = target && target.closest ? target.closest('a[target="_blank"]') : null;
      if (!link || !link.href) return;
      event.preventDefault();
      openExternal(link.href);
    },
    true
  );

  window.open = function (url) {
    if (url) openExternal(String(url));
    return null; // 새 창 객체는 없다
  };
})();
