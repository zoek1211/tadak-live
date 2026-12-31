/**
 * 목록 화면: 웹 홈(broadcasts/list.html)과 같은 캠프장 모양.
 * 큰 제목 → "지금 타는 중"(숲 앞에 첫 라이브의 큰 화면, 장작 위의 타닥이, 옆에 앉기) → "다시 보기" 줄.
 * 클래스 이름도 웹과 같게 두어 styles.css 가 웹 app.css 의 규칙을 그대로 옮겨 쓴다.
 */
import type { BroadcastList, LiveItem, RecordedItem } from "./api";
import { logs, mascotFace, playIcon, sitLimbs, treeline } from "./art";
import { el } from "./dom";
import { timeElement } from "./format";

export type ListState =
  | { kind: "loading" }
  | { kind: "error"; message: string }
  | { kind: "ok"; data: BroadcastList };

export interface ListHandlers {
  onOpenLive(item: LiveItem): void;
  onOpenLiveInBrowser(item: LiveItem): void;
  onOpenRecorded(item: RecordedItem): void;
  /** 서버 웹 화면(불 피우기 /live/new, 다시 보기 올리기 /broadcasts/new)을 앱 안 창으로 연다. path 는 서버 기준 경로 */
  onOpenWeb(path: string, title: string): void;
  onRetry(): void;
}

/** 앱에서는 방송 중인 라이브만 보인다(종료된 라이브는 볼 게 없다). */
export function onAirLives(list: BroadcastList): LiveItem[] {
  return list.live.filter((l) => l.status === "ON_AIR");
}

/** 방송자 이름. 탈퇴 등으로 비어 있으면 웹과 같은 대체 글 */
const owner = (name: string | null | undefined): string => name ?? "소유자 없음";

/** 누르면 처리기를 부르는 버튼. 앱에는 주소창이 없어 링크(a) 대신 button 으로 둔다 */
function button(className: string, text: string | Node[], onClick: () => void, attrs: Record<string, string> = {}): HTMLButtonElement {
  const node = el("button", { className, attrs: { type: "button", ...attrs } }, typeof text === "string" ? [] : text);
  if (typeof text === "string") node.textContent = text;
  node.addEventListener("click", onClick);
  return node;
}

/** "타는 중" 배지: 타닥이 실루엣 + 글자(웹 .badge-live) */
function liveBadge(): HTMLElement {
  return el("span", { className: "badge badge-live thumb-badge" }, [mascotFace("badge-mark", "base"), el("span", { text: "타는 중" })]);
}

/** 첫 번째 라이브: 숲 앞의 큰 화면과 그 아래 장작 위 타닥이, 제목과 옆에 앉기 */
function mainLive(item: LiveItem, h: ListHandlers): HTMLElement[] {
  const screen = button(
    "campfire__screen",
    [
      el("span", { className: "thumb-label", text: "방송 화면", attrs: { "aria-hidden": "true" } }),
      liveBadge(),
      el("span", { className: "thumb-chip", text: `불가에 ${item.viewerCount}명` }),
    ],
    () => h.onOpenLive(item),
    { "data-live-id": String(item.id), "aria-label": `${item.title} 보러 가기` },
  );
  // 앱 안 웹 창에서 막히는 경우(결제 팝업 등)를 위한 우회. 웹에는 없는 앱 전용 버튼이라 옆에 앉기 아래 작은 글자 버튼으로 둔다
  const browser = button("button button-ghost button-small", "브라우저로 열기", () => h.onOpenLiveInBrowser(item));
  // data-seated: 앉은 사람 수만큼 불이 커진다. 5명 이상은 가장 큰 불(styles.css 의 --fire, 웹과 같은 규칙)
  const seated = String(Math.min(item.viewerCount, 5));
  const ground = el("div", { className: "campfire__ground", attrs: { "data-seated": seated } }, [
    fire("base"),
    el("div", { className: "campfire__info" }, [
      el("h3", { className: "campfire__title", text: item.title }),
      // 누구의 불가에 몇 명이 앉아 있는지 한 문장으로(점으로 잇지 않는다)
      el("p", { className: "campfire__line", text: `${owner(item.ownerNickname)} 님의 불가에 ${item.viewerCount}명이 앉아 있어요` }),
      button("button button-large", "옆에 앉기", () => h.onOpenLive(item)),
      browser,
    ]),
  ]);
  return [screen, ground];
}

/** 장작에 걸터앉은 타닥이(몸 → 장작 → 손발 순서로 겹친다). base 면 불티 세 개가 오르고, sleepy(타는 불 없음)면 졸기만 한다 */
function fire(mood: "base" | "sleepy"): HTMLElement {
  const sparks = mood === "base" ? [0, 1, 2].map(() => el("span", { className: "campfire__spark", attrs: { "aria-hidden": "true" } })) : [];
  return el("div", { className: "campfire__fire" }, [...sparks, mascotFace("campfire__mascot", mood), logs(), sitLimbs()]);
}

/** 두 번째 라이브부터: 장면 아래 "다른 불가"의 작은 카드 */
function otherLiveCard(item: LiveItem, h: ListHandlers): HTMLElement {
  return el("li", {}, [
    button(
      "card",
      [
        el("div", { className: "thumb thumb-live" }, [
          el("span", { className: "thumb-label", text: "방송 화면", attrs: { "aria-hidden": "true" } }),
          liveBadge(),
          el("span", { className: "thumb-chip", text: `불가에 ${item.viewerCount}명` }),
        ]),
        el("strong", { className: "card-title", text: item.title }),
        el("span", { className: "card-meta" }, [
          el("span", { text: owner(item.ownerNickname) }),
          el("span", {}, [timeElement(item.startedAt), document.createTextNode(" 시작")]),
        ]),
      ],
      () => h.onOpenLive(item),
      { "data-live-id": String(item.id) },
    ),
  ]);
}

/**
 * "지금 타는 중" 캠프장 장면. 라이브가 없으면 졸고 있는 타닥이와 불 피우기.
 * canGoLive 가 false(송출하지 않는 Android 앱)면 불 피우기를 권하지 않고, 불이 켜지면 여기 보인다고만 알린다
 */
function campfire(lives: LiveItem[], h: ListHandlers, canGoLive: boolean): HTMLElement {
  const head = el("div", { className: "campfire__head" }, [
    el("h2", { text: "지금 타는 중", attrs: { id: "live-heading" } }),
    el("span", { className: "campfire__count", text: `${lives.length}곳` }),
  ]);
  const section = el("section", { className: "campfire", attrs: { "aria-labelledby": "live-heading" } }, [treeline(), head]);
  const [main, ...others] = lives;
  if (!main) {
    section.append(
      el("div", { className: "campfire__ground campfire__ground--quiet" }, [
        fire("sleepy"),
        el("div", { className: "campfire__info" }, [
          el("p", { className: "campfire__title", text: "아직 타는 불이 없어요." }),
          ...(canGoLive
            ? [
                el("p", { className: "campfire__line", text: "먼저 불을 피워 볼까요?" }),
                button("button button-large", "불 피우기", () => h.onOpenWeb("/live/new", "불 피우기")),
              ]
            : [el("p", { className: "campfire__line", text: "누군가 불을 피우면 여기에 보여요." })]),
        ]),
      ]),
    );
    return section;
  }
  section.append(...mainLive(main, h));
  if (others.length > 0) {
    section.append(
      el("div", { className: "campfire__others" }, [
        el("h3", { text: "다른 불가" }),
        el("ul", { className: "broadcast-grid" }, others.map((l) => otherLiveCard(l, h))),
      ]),
    );
  }
  return section;
}

/** 다시 보기 줄의 카드 하나: 재생 표시 썸네일, 제목, 방송자와 올린 시각(두 줄) */
function recordedCard(item: RecordedItem, h: ListHandlers): HTMLElement {
  return el("li", {}, [
    button(
      "card",
      [
        el("div", { className: "thumb thumb-replay" }, [
          playIcon(),
          el("span", { className: "thumb-chip", text: item.videoSource === "UPLOADED" ? "올린 영상" : "외부 영상" }),
        ]),
        el("strong", { className: "card-title", text: item.title }),
        el("span", { className: "card-meta" }, [
          el("span", { text: owner(item.ownerNickname) }),
          timeElement(item.registeredAt),
        ]),
      ],
      () => h.onOpenRecorded(item),
      { "data-recorded-id": String(item.id) },
    ),
  ]);
}

/** "다시 보기" 선반. 비어 있으면 무엇이 비었는지와 채우는 한 가지 일(올리기) */
function replayShelf(items: RecordedItem[], h: ListHandlers): HTMLElement {
  const body =
    items.length > 0
      ? el("ul", { className: "replay-rail" }, items.map((r) => recordedCard(r, h)))
      : el("div", { className: "empty-state" }, [
          el("p", { text: "아직 다시 보기가 없어요. 첫 영상을 올려 볼까요?" }),
          button("button button-secondary", "다시 보기 올리기", () => h.onOpenWeb("/broadcasts/new", "다시 보기 올리기")),
        ]);
  return el("div", { className: "home-shelves" }, [
    el("section", { className: "shelf", attrs: { "aria-labelledby": "replay-heading" } }, [
      el("div", { className: "shelf-head" }, [
        el("h2", { text: "다시 보기", attrs: { id: "replay-heading" } }),
        el("span", { className: "shelf-note", text: "지난 불가의 이야기" }),
      ]),
      body,
    ]),
  ]);
}

/**
 * 목록 화면을 상태(불러오는 중·오류·받음)에 맞게 다시 그린다.
 * canGoLive: 이 앱에서 송출(불 피우기)을 권해도 되는지. Android 앱은 아직 송출하지 않아 false 로 부른다(main.ts)
 */
export function renderList(root: HTMLElement, state: ListState, h: ListHandlers, canGoLive = true): void {
  if (state.kind === "loading") {
    root.replaceChildren(el("p", { className: "status", text: "방송 목록을 불러오는 중이에요…" }));
    return;
  }
  if (state.kind === "error") {
    const retry = button("button", "다시 시도", () => h.onRetry());
    root.replaceChildren(el("div", { className: "status error" }, [mascotFace("status-mascot", "sleepy"), el("p", { text: state.message }), retry]));
    return;
  }
  const lives = onAirLives(state.data);
  root.replaceChildren(
    // home--live: 라이브가 있으면 인사를 줄이고 방송 장면을 한 화면에 담는다(웹과 같다)
    el("div", { className: lives.length > 0 ? "home home--live" : "home" }, [
      // 첫 화면: 웹 홈과 같은 큰 제목 한 줄과 한 문장.
      // 송출하지 않는 Android 앱(canGoLive=false)에서는 "불을 피우고"를 빼야 불 피우기 버튼을 찾게 하지 않는다
      el("section", { className: "home-hero" }, [
        el("h1", { text: "불 켜면 모인다." }),
        el("p", {
          text: canGoLive ? "휴대폰 하나로 불을 피우고, 불가에 둘러앉아 같이 봐요." : "불이 켜지면 불가에 둘러앉아 같이 봐요.",
        }),
      ]),
      campfire(lives, h, canGoLive),
      replayShelf(state.data.recorded, h),
    ]),
  );
}
