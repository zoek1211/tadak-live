/**
 * 녹화방송 플레이어: 앱 안에서 playbackUrl 을 재생한다(탐색은 서버의 Range 206). 댓글, 내 영상의 제목 수정·삭제(#202),
 * 남의 영상의 신고·차단도 웹 화면을 열지 않고 여기서 한다. 장작 넣기(후원)만 웹 화면에서 한다.
 */
import type { RecordedItem } from "./api";
import { commentSection } from "./comments";
import { el } from "./dom";
import { timeElement } from "./format";
import type { LoginCheck } from "./login-state";
import { type ActionArea, actionArea, blockPanel, button, deletePanel, editPanel, loginPanel, reportPanel } from "./panels";
import type { ReplayApi } from "./replay-api";

/** 제목의 최대 길이(서버의 RecordedBroadcast.MAX_TITLE_LENGTH). */
const MAX_TITLE_LENGTH = 200;

/** 플레이어가 화면 밖과 주고받는 일. */
export interface PlayerHandlers {
  onBack(): void;
  onOpenWeb(item: RecordedItem): void;
  onOpenInBrowser(item: RecordedItem): void;
  /** 로그인 화면을 연다. */
  onLogin(): void;
  /** 로그인한 회원이 올린 영상인지. 확인하지 못하면 "unknown" 을 준다(던지지 않는다). */
  isMine(item: RecordedItem): Promise<LoginCheck>;
  /** 영상을 지우고 화면을 옮긴다. 지우지 못하면 던진다. */
  onDelete(item: RecordedItem): Promise<void>;
  /** 제목을 고쳤다. 목록이 들고 있는 제목도 맞춘다. */
  onRenamed(item: RecordedItem, title: string): void;
  /** 잠깐 떠 있는 안내를 띄운다. */
  notify(message: string): void;
  api: ReplayApi;
}

/** 그려 둔 플레이어. */
export interface PlayerView {
  /** 내 영상인지와 댓글을 다시 확인하고 그 부분만 고친다. 플레이어를 다시 그리면 재생이 끊긴다. */
  refresh(): Promise<void>;
}

/**
 * 플레이어 화면을 그린다. donations 면 웹 화면의 장작 넣기(후원)로 가는 버튼을 둔다: 휴대폰 앱에는 후원이 없다
 * (SPEC-mobile-app.md 결정 7). 수정·삭제나 신고·차단 버튼은 내 영상인지 답이 온 뒤에 붙인다: 확인이 늦거나 실패해도 재생은 그대로 된다.
 * 로그인이 바뀌었을 수 있으면 부르는 쪽이 돌려받은 refresh 를 부른다.
 */
export function renderPlayer(root: HTMLElement, item: RecordedItem, h: PlayerHandlers, donations = true): PlayerView {
  const video = el("video", { className: "player", attrs: { src: item.playbackUrl, preload: "metadata" } });
  video.controls = true;
  video.playsInline = true;
  const notice = el("p", { className: "status error", attrs: { hidden: "" } });
  video.addEventListener("error", () => {
    notice.textContent = "영상을 재생하지 못했어요. 브라우저로 열어 보거나 잠시 뒤 다시 해 주세요.";
    notice.removeAttribute("hidden");
  });
  const title = el("h1", { text: item.title });
  const owned = el("div");
  const comments = commentSection(item.id, h.api, h);
  root.replaceChildren(
    el("section", { className: "player-view" }, [
      button("목록으로", "button button-ghost", () => h.onBack()),
      video,
      notice,
      title,
      // 방송자와 올린 시각은 점으로 잇지 않고 칸을 나눈다(styles.css .card-meta)
      el("p", { className: "card-meta" }, [
        el("span", { text: item.ownerNickname ?? "소유자 없음" }),
        timeElement(item.registeredAt),
      ]),
      owned,
      comments.node,
      el("div", { className: "actions" }, [
        ...(donations ? [button("장작 넣기는 웹에서", "button button-secondary button-small", () => h.onOpenWeb(item))] : []),
        button("브라우저로 열기", "button button-ghost button-small", () => h.onOpenInBrowser(item)),
      ]),
    ]),
  );

  /** 내 영상의 버튼: 제목 수정, 삭제. */
  const ownerActions = (): ActionArea =>
    actionArea([
      {
        text: "제목 수정",
        panel: (area) =>
          editPanel({ label: "제목 수정", value: title.textContent ?? "", maxLength: MAX_TITLE_LENGTH, multiline: false }, async (text) => {
            const saved = await h.api.rename(item.id, text);
            title.textContent = saved;
            h.onRenamed(item, saved);
            area.close();
          }, area.close),
      },
      {
        text: "삭제",
        panel: (area) =>
          deletePanel(
            "이 다시 보기를 지울까요? 되돌릴 수 없어요.",
            "영상을 지웠는지 확인하지 못했어요. 인터넷 연결과 로그인을 확인하고 다시 해 주세요.",
            () => h.onDelete(item),
            area.close,
          ),
      },
    ]);

  /** 남의 영상의 버튼: 신고, 차단. 소유자 없는 옛 방송은 신고하거나 차단할 회원이 없어 방송 신고만 둔다. */
  const guestActions = (): ActionArea => {
    const owner = item.ownerNickname;
    // 비로그인이면 신고 내용을 적기 전에 로그인을 안내한다. 아직 모르면 그냥 펼친다: 서버가 401 로 다시 알려 준다
    const needsLogin = (area: ActionArea, panel: () => HTMLElement): HTMLElement =>
      comments.loggedIn() === false ? loginPanel(h.onLogin, area.close) : panel();
    const reported = (area: ActionArea) => () => {
      area.close();
      h.notify("신고를 받았어요.");
    };
    return actionArea([
      {
        text: "방송 신고",
        panel: (area) => needsLogin(area, () => reportPanel(h.api, "RECORDED", item.id, title.textContent ?? "", reported(area), area.close)),
      },
      ...(owner === null ? [] : [
        {
          text: "방송자 신고",
          panel: (area: ActionArea) => needsLogin(area, () => reportPanel(h.api, "BROADCAST_OWNER", item.id, owner, reported(area), area.close)),
        },
        {
          text: "방송자 차단",
          panel: (area: ActionArea) => needsLogin(area, () =>
            blockPanel(owner, async () => {
              await h.api.block("BROADCAST_OWNER", item.id);
              area.close();
              h.notify("차단했어요.");
              void comments.reloadAfterChange(); // 이 회원의 댓글이 바로 사라지게
            }, area.close)),
        },
      ]),
    ]);
  };

  /** 지금 그려 둔 버튼이 내 영상의 것인가. 아직 없으면 null. */
  let shown: boolean | null = null;
  // 가장 최근 확인의 번호. 먼저 보낸 확인은 로그인하기 전의 답일 수 있어, 늦게 온 옛 답은 버린다
  let latest = 0;
  const refreshOwnership = async (): Promise<void> => {
    const mine = ++latest;
    const answer = await h.isMine(item);
    // 모르면 지금 모습을 둔다: 잠깐 끊겼다고 누르려던 버튼이나 삭제 확인이 사라지지 않게. 같은 답이면 적던 신고를 지우지 않는다
    if (mine !== latest || answer === "unknown" || answer === shown) return;
    shown = answer;
    owned.replaceChildren((answer ? ownerActions() : guestActions()).node);
  };
  void refreshOwnership();
  return {
    refresh: async () => {
      await Promise.all([refreshOwnership(), comments.reload()]);
      // 로그인하고 돌아왔는데 여전히 남의 영상이면 refreshOwnership 은 버튼을 그대로 둔다. 쓸모없어진 로그인 안내만 닫는다
      if (comments.loggedIn() && owned.querySelector(".login-panel")) owned.replaceChildren(guestActions().node);
    },
  };
}
