/** 녹화방송 플레이어: 앱 안에서 playbackUrl 을 재생한다(탐색은 서버의 Range 206). 내 영상이면 여기서 바로 지울 수 있다(#202). 댓글·장작 넣기·수정은 웹 화면에서. */
import type { RecordedItem } from "./api";
import { el } from "./dom";
import { timeElement } from "./format";
import type { LoginCheck } from "./login-state";

export interface PlayerHandlers {
  onBack(): void;
  onOpenWeb(item: RecordedItem): void;
  onOpenInBrowser(item: RecordedItem): void;
  /** 로그인한 회원이 올린 영상인지. 확인하지 못하면 "unknown" 을 준다(던지지 않는다). */
  isMine(item: RecordedItem): Promise<LoginCheck>;
  /** 영상을 지우고 화면을 옮긴다. 지우지 못하면 던진다. */
  onDelete(item: RecordedItem): Promise<void>;
}

/** 그려 둔 플레이어. */
export interface PlayerView {
  /** 내 영상인지 다시 묻고 삭제 영역만 고친다. 플레이어를 다시 그리면 재생이 끊긴다. */
  refreshOwnership(): Promise<void>;
}

function button(text: string, className: string, onClick: () => void): HTMLButtonElement {
  const node = el("button", { className, text, attrs: { type: "button" } });
  node.addEventListener("click", onClick);
  return node;
}

/**
 * 삭제 버튼과, 누르면 그 자리에 나오는 확인. window.confirm 을 쓰지 않는다: 웹뷰의 confirm 은 플랫폼마다 다르게 동작해
 * 묻지 않고 지나갈 수 있는데, 삭제는 되돌릴 수 없다.
 */
function deleteControl(item: RecordedItem, onDelete: PlayerHandlers["onDelete"]): HTMLElement {
  const area = el("div", { className: "delete-area" });
  const ask = button("삭제", "button button-secondary button-small", () => {
    const error = el("p", { className: "delete-error", attrs: { role: "alert" } });
    const confirm = button("지우기", "button button-small", () => {
      // 답을 기다리는 동안 두 번 보내거나 취소한 것처럼 보이지 않게 둘 다 막는다
      confirm.disabled = cancel.disabled = true;
      confirm.textContent = "지우는 중…";
      error.textContent = "";
      onDelete(item).catch(() => {
        confirm.disabled = cancel.disabled = false;
        confirm.textContent = "지우기";
        error.textContent = "영상을 지웠는지 확인하지 못했어요. 인터넷 연결과 로그인을 확인하고 다시 해 주세요.";
      });
    });
    const cancel = button("취소", "button button-ghost button-small", () => {
      area.replaceChildren(ask);
      ask.focus();
    });
    area.replaceChildren(
      el("div", { className: "delete-confirm", attrs: { role: "group", "aria-label": "삭제 확인" } }, [
        el("p", { text: "이 다시 보기를 지울까요? 되돌릴 수 없어요." }),
        el("div", { className: "actions" }, [confirm, cancel]),
        error,
      ]),
    );
    // 누른 버튼이 사라지므로 초점을 옮긴다. 엔터를 이어 눌러도 지워지지 않게 취소에 둔다
    cancel.focus();
  });
  area.append(ask);
  return area;
}

/**
 * 플레이어 화면을 그린다. phone 이면 웹 화면으로 가는 버튼에 장작 넣기(후원)를 적지 않는다: 휴대폰 앱에는 후원이 없다
 * (SPEC-mobile-app.md 결정 7). 이 이름은 남의 영상에도 같다: 수정·삭제 버튼은 웹 화면이 올린 회원에게만 그린다.
 * 앱의 삭제 버튼은 내 영상이라는 답이 온 뒤에 붙인다: 확인이 늦거나 실패해도 재생은 그대로 된다.
 * 로그인이 바뀌었을 수 있으면 부르는 쪽이 돌려받은 refreshOwnership 을 부른다.
 */
export function renderPlayer(root: HTMLElement, item: RecordedItem, h: PlayerHandlers, phone = false): PlayerView {
  const video = el("video", { className: "player", attrs: { src: item.playbackUrl, preload: "metadata" } });
  video.controls = true;
  video.playsInline = true;
  const notice = el("p", { className: "status error", attrs: { hidden: "" } });
  video.addEventListener("error", () => {
    notice.textContent = "영상을 재생하지 못했어요. 웹에서 열어 보거나 잠시 뒤 다시 해 주세요.";
    notice.removeAttribute("hidden");
  });
  const view = el("section", { className: "player-view" }, [
    button("목록으로", "button button-ghost", () => h.onBack()),
    video,
    notice,
    el("h1", { text: item.title }),
    // 방송자와 올린 시각은 점으로 잇지 않고 칸을 나눈다(styles.css .card-meta)
    el("p", { className: "card-meta" }, [
      el("span", { text: item.ownerNickname ?? "소유자 없음" }),
      timeElement(item.registeredAt),
    ]),
    el("div", { className: "actions" }, [
      button(phone ? "댓글·수정·삭제" : "댓글·장작 넣기는 웹에서", "button", () => h.onOpenWeb(item)),
      button("브라우저로 열기", "button button-ghost button-small", () => h.onOpenInBrowser(item)),
    ]),
  ]);
  root.replaceChildren(view);

  let control: HTMLElement | null = null;
  // 가장 최근 확인의 번호. 먼저 보낸 확인은 로그인하기 전의 답일 수 있어, 늦게 온 옛 답은 버린다
  let latest = 0;
  const refreshOwnership = async (): Promise<void> => {
    const mine = ++latest;
    const answer = await h.isMine(item);
    // 모르면 지금 모습을 둔다: 잠깐 끊겼다고 누르려던 버튼이나 삭제 확인이 사라지지 않게
    if (mine !== latest || answer === "unknown") return;
    if (answer && !control) {
      control = deleteControl(item, h.onDelete);
      view.append(control);
    } else if (!answer) {
      control?.remove();
      control = null;
    }
  };
  void refreshOwnership();
  return { refreshOwnership };
}
