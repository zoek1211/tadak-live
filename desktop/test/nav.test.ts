import { describe, expect, it, vi } from "vitest";
import { parseBroadcastList } from "../src/api";
import { createNav, type HistoryLike, type PopStateSource } from "../src/nav";
import { sampleResponse } from "./fixtures";

const item = parseBroadcastList(sampleResponse).recorded[0];

/**
 * 가짜 history: pushState·replaceState 는 state 를 바꾸고, back 은 부른 것만 기록한다.
 * 실제 브라우저의 back 도 비동기라 popstate 가 오기 전까지 state 가 그대로인 것과 같다.
 */
function fakeHistory(state: unknown = null) {
  const h = {
    state,
    pushState: vi.fn((data: unknown) => {
      h.state = data;
    }),
    replaceState: vi.fn((data: unknown) => {
      h.state = data;
    }),
    back: vi.fn(),
  };
  return h satisfies HistoryLike;
}

/** 가짜 popstate 출처: fire() 로 브라우저가 popstate 를 보낸 것처럼 한다. */
function fakeEvents() {
  const listeners = new Set<() => void>();
  const events: PopStateSource & { fire(): void } = {
    addEventListener: (_type, listener) => void listeners.add(listener),
    removeEventListener: (_type, listener) => void listeners.delete(listener),
    fire: () => listeners.forEach((l) => l()),
  };
  return events;
}

describe("createNav", () => {
  it("처음에는 목록 화면이다", () => {
    expect(createNav(fakeHistory(), fakeEvents()).current()).toBeNull();
  });

  it("다시 보기를 열면 기록을 하나 쌓고, 지금 화면이 그 녹화방송이다", () => {
    const history = fakeHistory();
    const nav = createNav(history, fakeEvents());

    nav.openPlayer(item);

    expect(history.pushState).toHaveBeenCalledTimes(1);
    // 방송 정보는 저장하지 않고 id 만: 새로 고침 뒤에는 새로 받은 목록에서 찾는다
    expect(nav.current()).toEqual({ view: "player", id: item.id });
  });

  it("목록으로는 기록을 되돌리기만 하고 새로 쌓지 않는다", () => {
    const history = fakeHistory();
    const nav = createNav(history, fakeEvents());
    nav.openPlayer(item);

    nav.back();

    expect(history.back).toHaveBeenCalledTimes(1);
    expect(history.pushState).toHaveBeenCalledTimes(1);
  });

  it("되돌리는 중에 목록으로를 또 눌러도 기록은 한 칸만 되돌린다", () => {
    const history = fakeHistory();
    const nav = createNav(history, fakeEvents());
    nav.openPlayer(item);

    nav.back();
    nav.back();

    expect(history.back).toHaveBeenCalledTimes(1);
  });

  it("popstate 가 오면 다시 되돌릴 수 있다", () => {
    const history = fakeHistory();
    const events = fakeEvents();
    const nav = createNav(history, events);
    nav.openPlayer(item);
    nav.back();
    events.fire();

    nav.openPlayer(item);
    nav.back();

    expect(history.back).toHaveBeenCalledTimes(2);
  });

  it("목록 화면에서는 되돌리지 않는다(앱 밖이나 앞 웹 페이지로 나가지 않게)", () => {
    const history = fakeHistory();
    createNav(history, fakeEvents()).back();
    expect(history.back).not.toHaveBeenCalled();
  });

  it("popstate 마다 등록한 처리기를 부른다", () => {
    const events = fakeEvents();
    const nav = createNav(fakeHistory(), events);
    const listener = vi.fn();
    nav.onChange(listener);

    events.fire();

    expect(listener).toHaveBeenCalledTimes(1);
  });

  it("clear 는 기록을 쌓지 않고 지금 기록을 목록 상태로 바꾼다", () => {
    const history = fakeHistory({ view: "player", id: 7 });
    const nav = createNav(history, fakeEvents());

    nav.clear();

    expect(nav.current()).toBeNull();
    expect(history.replaceState).toHaveBeenCalledTimes(1);
    expect(history.pushState).not.toHaveBeenCalled();
  });

  it("dispose 뒤에는 popstate 가 와도 처리기를 부르지 않는다", () => {
    const events = fakeEvents();
    const nav = createNav(fakeHistory(), events);
    const listener = vi.fn();
    nav.onChange(listener);

    nav.dispose();
    events.fire();

    expect(listener).not.toHaveBeenCalled();
  });

  it("새로 고침 뒤처럼 기록에 녹화방송이 남아 있으면 그 화면을 돌려준다", () => {
    expect(createNav(fakeHistory({ view: "player", id: 7 }), fakeEvents()).current()).toEqual({ view: "player", id: 7 });
  });

  it.each([
    ["다른 코드가 쓴 값", { foo: 1 }],
    ["문자열", "player"],
    ["id 가 없는 플레이어", { view: "player" }],
    ["id 가 숫자가 아님", { view: "player", id: "7" }],
  ])("기록 값이 %s 이면 목록 화면으로 본다", (_name, state) => {
    expect(createNav(fakeHistory(state), fakeEvents()).current()).toBeNull();
  });
});
