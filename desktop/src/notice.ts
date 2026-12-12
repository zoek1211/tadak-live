/**
 * 화면 위에 잠깐 떠 있는 안내(토스트). 목록·플레이어 화면을 다시 그려도 지워지지 않게 #app 밖(body)에 둔다.
 * 지금은 웹 화면을 열지 못했을 때(서버에 닿지 않음) 알리는 데 쓴다.
 */

/** 안내가 떠 있는 시간. 읽을 시간을 주되 화면을 오래 가리지 않게. */
const VISIBLE_MS = 4000;

let hideTimer: ReturnType<typeof setTimeout> | undefined;

/** 안내 문구를 보여 준다. 여러 번 불러도 요소는 하나만 두고 문구와 숨김 시각을 새로 한다. */
export function showNotice(message: string, doc: Document = document): void {
  let node = doc.querySelector<HTMLElement>("[data-app-notice]");
  if (!node) {
    node = doc.createElement("p");
    node.dataset.appNotice = "";
    node.className = "app-notice";
    // 화면 읽기 프로그램이 하던 말을 끊지 않고 읽어 주도록 status(polite)
    node.setAttribute("role", "status");
    doc.body.append(node);
  }
  node.textContent = message; // 문구는 글자로만(HTML 로 해석하지 않음)
  node.hidden = false;
  clearTimeout(hideTimer);
  const shown = node;
  hideTimer = setTimeout(() => {
    shown.hidden = true;
  }, VISIBLE_MS);
}
