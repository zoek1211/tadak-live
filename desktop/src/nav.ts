/**
 * 앱 화면 기록: 다시 보기를 브라우저 기록(history)에 남긴다. 그래야 "← 목록으로" 버튼, iOS 스와이프, Android 뒤로 가기가
 * 모두 같은 길(history.back → popstate)로 목록에 돌아온다. 화면을 다시 그리는 일은 popstate 를 듣는 main.ts 가 맡는다.
 */
import type { RecordedItem } from "./api";

/** history 에 저장하는 값. 목록 화면은 null. item 을 통째로 넣는 이유: 새로 고침으로 목록에서 빠진 방송도 돌아왔을 때 다시 그릴 수 있다. */
export type ViewState = { view: "player"; item: RecordedItem } | null;

/** window.history 중 쓰는 부분만. 테스트에서 가짜로 바꿔 끼운다. */
export interface HistoryLike {
  readonly state: unknown;
  pushState(data: unknown, unused: string): void;
  back(): void;
}

export interface Nav {
  /** 다시 보기를 열며 기록을 하나 쌓는다. */
  openPlayer(item: RecordedItem): void;
  /** 목록으로: 기록을 하나 되돌린다. 새 기록을 쌓지 않으니 오가도 기록이 불어나지 않는다. */
  back(): void;
  /** 지금 기록이 가리키는 화면. 알아볼 수 없는 값은 목록(null)으로 본다. */
  current(): ViewState;
}

/** history.state 는 다른 코드나 이전 버전 앱이 쓴 값일 수 있어 모양을 확인한다. */
function isPlayerState(value: unknown): value is { view: "player"; item: RecordedItem } {
  if (typeof value !== "object" || value === null) return false;
  const v = value as { view?: unknown; item?: unknown };
  return v.view === "player" && typeof v.item === "object" && v.item !== null;
}

export function createNav(history: HistoryLike = window.history): Nav {
  return {
    openPlayer(item) {
      const state: ViewState = { view: "player", item };
      history.pushState(state, "");
    },
    back() {
      history.back();
    },
    current() {
      return isPlayerState(history.state) ? history.state : null;
    },
  };
}
