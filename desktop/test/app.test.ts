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

  beforeEach(() => {
    document.body.innerHTML = '<span id="header-actions"></span><main id="app"></main>';
    vi.stubGlobal(
      "fetch",
      vi.fn(async () => new Response(JSON.stringify(sampleResponse), { headers: { "Content-Type": "application/json" } })),
    );
  });

  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it("기록에 남은 녹화방송이 새로 받은 목록에 없으면 목록을 보여 준다", async () => {
    history.replaceState({ view: "player", id: 999_999 }, "");

    start();

    await vi.waitFor(() => expect(recordedCard()).not.toBeNull());
    expect(document.querySelector(".player-view")).toBeNull();
  });

  it("녹화방송을 열고 목록으로를 누르면 popstate 로 목록이 다시 그려진다", async () => {
    history.replaceState(null, "");
    start();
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
