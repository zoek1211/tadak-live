import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { APP_TITLE, start } from "../src/main";
import { sampleResponse } from "./fixtures";

describe("앱 뼈대", () => {
  it("창 제목은 타닥 라이브", () => {
    expect(APP_TITLE).toBe("타닥 라이브");
  });
});

/**
 * 연결 테스트: nav.ts 단위 테스트는 history 를 감싼 부분만 본다.
 * 여기서는 main.ts 가 popstate 와 화면 그리기를 제대로 이었는지(뒤로 가기 → 목록)를 jsdom 의 실제 history 로 확인한다.
 */
describe("앱 화면 기록", () => {
  const recordedCard = () => document.querySelector<HTMLButtonElement>("[data-recorded-id]");
  const button = (text: string) => [...document.querySelectorAll("button")].find((b) => b.textContent === text)!;
  /** 브라우저의 history.back 은 비동기라 popstate 를 기다린다. main.ts 의 처리기가 먼저 등록돼 있어 그 뒤에 풀린다. */
  const nextPopState = () => new Promise((resolve) => window.addEventListener("popstate", resolve, { once: true }));
  /** start() 가 돌려준 정리 함수. 테스트마다 처리기·타이머를 떼어 다음 테스트에 남지 않게 한다. */
  let stop: () => void = () => {};

  beforeEach(() => {
    document.body.innerHTML = '<span id="header-actions"></span><main id="app"></main>';
    vi.stubGlobal(
      "fetch",
      vi.fn(async () => new Response(JSON.stringify(sampleResponse), { headers: { "Content-Type": "application/json" } })),
    );
  });

  afterEach(() => {
    stop();
    vi.unstubAllGlobals();
  });

  it("기록에 남은 녹화방송이 새로 받은 목록에 없으면 목록을 보여 준다", async () => {
    history.replaceState({ view: "player", id: 999_999 }, "");

    stop = start();

    await vi.waitFor(() => expect(recordedCard()).not.toBeNull());
    expect(document.querySelector(".player-view")).toBeNull();
    // 화면과 기록이 어긋나지 않게 기록도 목록 상태로 고쳐 둔다
    expect(history.state).toBeNull();
  });

  it("녹화방송을 열고 목록으로를 누르면 popstate 로 목록이 다시 그려진다", async () => {
    history.replaceState(null, "");
    stop = start();
    await vi.waitFor(() => expect(recordedCard()).not.toBeNull());

    recordedCard()!.click();
    expect(document.querySelector(".player-view")).not.toBeNull();

    const popped = nextPopState();
    button("← 목록으로").click();
    await popped;

    expect(document.querySelector(".player-view")).toBeNull();
    expect(recordedCard()).not.toBeNull();
  });
});
