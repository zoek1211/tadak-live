/**
 * 앱 화면 기록: 다시 보기를 브라우저 기록(history)에 남긴다. 그래야 "← 목록으로" 버튼, iOS 스와이프, Android 뒤로 가기가
 * 모두 같은 길(history.back → popstate)로 목록에 돌아온다. popstate 를 받아 화면을 다시 그리는 일은 onChange 처리기(main.ts)가 한다.
 */
import type { RecordedItem } from "./api";

/**
 * history 에 저장하는 값. 목록 화면은 null.
 * 방송 정보는 저장하지 않고 id 만 둔다: 새로 고침 뒤에는 새로 받은 목록에서 찾아 그리므로, 그사이 삭제·수정된 방송을 옛 정보로 그리지 않는다.
 */
export type ViewState = { view: "player"; id: number } | null;

/** window.history 중 쓰는 부분만. 테스트에서 가짜로 바꿔 끼운다. */
export interface HistoryLike {
  readonly state: unknown;
  pushState(data: unknown, unused: string): void;
  replaceState(data: unknown, unused: string): void;
  back(): void;
}

/** popstate 를 보내는 곳(보통 window). 테스트에서 가짜로 바꿔 끼운다. */
export interface PopStateSource {
  addEventListener(type: "popstate", listener: () => void): void;
  removeEventListener(type: "popstate", listener: () => void): void;
}

export interface Nav {
  /** 다시 보기를 열며 기록을 하나 쌓는다. */
  openPlayer(item: RecordedItem): void;
  /** 목록으로: 기록을 하나 되돌린다. 새 기록을 쌓지 않으니 오가도 기록이 불어나지 않는다. */
  back(): void;
  /** 지금 기록이 가리키는 화면. 알아볼 수 없는 값은 목록(null)으로 본다. */
  current(): ViewState;
  /**
   * 지금 기록을 목록 상태로 바꾼다. 기록이 가리키는 녹화방송을 목록에서 못 찾아 목록을 보여 줄 때, 화면과 기록이 어긋나지 않게 쓴다.
   * pushState 가 아니라 replaceState: 사용자가 이동한 게 아니라 같은 칸을 고치는 것이라 기록을 쌓으면 안 된다.
   */
  clear(): void;
  /** 뒤로·앞으로 이동(popstate)마다 부를 처리기를 등록한다. */
  onChange(listener: () => void): void;
  /** popstate 처리기를 뗀다(테스트 정리용). */
  dispose(): void;
}

/** history.state 는 다른 코드나 이전 버전 앱이 쓴 값일 수 있어 모양을 확인한다. */
function isPlayerState(value: unknown): value is { view: "player"; id: number } {
  if (typeof value !== "object" || value === null) return false;
  const v = value as { view?: unknown; id?: unknown };
  return v.view === "player" && typeof v.id === "number";
}

export function createNav(history: HistoryLike = window.history, events: PopStateSource = window): Nav {
  const listeners: Array<() => void> = [];
  // history.back() 은 비동기다. popstate 가 오기 전에 버튼을 또 누르면 기록을 두 칸 되돌려 앱 밖(또는 앞의 웹 페이지)으로 나간다
  let goingBack = false;

  const current = (): ViewState => (isPlayerState(history.state) ? history.state : null);

  const onPopState = () => {
    goingBack = false;
    listeners.forEach((listener) => listener());
  };
  events.addEventListener("popstate", onPopState);

  return {
    openPlayer(item) {
      const state: ViewState = { view: "player", id: item.id };
      history.pushState(state, "");
    },
    back() {
      // 목록 화면에서는 되돌릴 화면이 없다(되돌리면 앱 밖으로 나간다)
      if (goingBack || current() === null) return;
      goingBack = true;
      history.back();
    },
    current,
    clear() {
      history.replaceState(null, "");
    },
    onChange(listener) {
      listeners.push(listener);
    },
    dispose() {
      events.removeEventListener("popstate", onPopState);
    },
  };
}
