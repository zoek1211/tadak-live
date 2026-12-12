import { describe, expect, it, vi } from "vitest";
import { parseBroadcastList } from "../src/api";
import { createNav, type HistoryLike } from "../src/nav";
import { sampleResponse } from "./fixtures";

const item = parseBroadcastList(sampleResponse).recorded[0];

/** 가짜 history: pushState 가 state 를 바꾸도록 해서 실제 브라우저처럼 동작하게 한다. back 은 부른 것만 기록한다. */
function fakeHistory(state: unknown = null) {
  const h = {
    state,
    pushState: vi.fn((data: unknown) => {
      h.state = data;
    }),
    back: vi.fn(),
  };
  return h satisfies HistoryLike;
}

describe("createNav", () => {
  it("처음에는 목록 화면이다", () => {
    expect(createNav(fakeHistory()).current()).toBeNull();
  });

  it("다시 보기를 열면 기록을 하나 쌓고, 지금 화면이 그 플레이어다", () => {
    const history = fakeHistory();
    const nav = createNav(history);

    nav.openPlayer(item);

    expect(history.pushState).toHaveBeenCalledTimes(1);
    expect(nav.current()).toEqual({ view: "player", item });
  });

  it("목록으로는 기록을 되돌리기만 하고 새로 쌓지 않는다", () => {
    const history = fakeHistory();
    const nav = createNav(history);
    nav.openPlayer(item);

    nav.back();

    expect(history.back).toHaveBeenCalledTimes(1);
    expect(history.pushState).toHaveBeenCalledTimes(1);
  });

  it("새로 고침 뒤처럼 기록에 플레이어가 남아 있으면 그 화면을 돌려준다", () => {
    expect(createNav(fakeHistory({ view: "player", item })).current()).toEqual({ view: "player", item });
  });

  it.each([
    ["다른 코드가 쓴 값", { foo: 1 }],
    ["문자열", "player"],
    ["item 이 없는 플레이어", { view: "player" }],
    ["item 이 객체가 아님", { view: "player", item: "x" }],
  ])("기록 값이 %s 이면 목록 화면으로 본다", (_name, state) => {
    expect(createNav(fakeHistory(state)).current()).toBeNull();
  });
});
