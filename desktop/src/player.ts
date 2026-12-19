/** 녹화방송 플레이어: 앱 안에서 playbackUrl 을 재생한다(탐색은 서버의 Range 206). 댓글·장작 넣기는 웹 화면에서. */
import type { RecordedItem } from "./api";
import { el } from "./dom";
import { formatTime } from "./format";

export interface PlayerHandlers {
  onBack(): void;
  onOpenWeb(item: RecordedItem): void;
  onOpenInBrowser(item: RecordedItem): void;
}

function button(text: string, className: string, onClick: () => void): HTMLButtonElement {
  const node = el("button", { className, text, attrs: { type: "button" } });
  node.addEventListener("click", onClick);
  return node;
}

export function renderPlayer(root: HTMLElement, item: RecordedItem, h: PlayerHandlers): void {
  const video = el("video", { className: "player", attrs: { src: item.playbackUrl, preload: "metadata" } });
  video.controls = true;
  video.playsInline = true;
  const notice = el("p", { className: "status error", attrs: { hidden: "" } });
  video.addEventListener("error", () => {
    notice.textContent = "영상을 재생하지 못했어요. 웹에서 열어 보거나 잠시 뒤 다시 해 주세요.";
    notice.removeAttribute("hidden");
  });
  root.replaceChildren(
    el("section", { className: "player-view" }, [
      button("목록으로", "button button-ghost", () => h.onBack()),
      video,
      notice,
      el("h1", { text: item.title }),
      // 방송자와 올린 시각은 점으로 잇지 않고 칸을 나눈다(styles.css .card-meta)
      el("p", { className: "card-meta" }, [
        el("span", { text: item.ownerNickname ?? "소유자 없음" }),
        el("time", { text: formatTime(item.registeredAt) }),
      ]),
      el("div", { className: "actions" }, [
        button("댓글·장작 넣기는 웹에서", "button", () => h.onOpenWeb(item)),
        button("브라우저로 열기", "button button-ghost button-small", () => h.onOpenInBrowser(item)),
      ]),
    ]),
  );
}
