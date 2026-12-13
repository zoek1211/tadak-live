import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { APP_TITLE, start } from "../src/main";
import { sampleResponse } from "./fixtures";
import indexHtml from "../index.html?raw"; // 실행하지 않고 글자로 읽는다(Vite raw): 실제 앱 머리글의 로고 마크업을 확인한다

describe("앱 뼈대", () => {
  it("창 제목은 타닥 라이브", () => {
    expect(APP_TITLE).toBe("타닥 라이브");
  });
});

/**
 * 연결 테스트: nav.ts 단위 테스트는 history 를 감싼 부분만 본다.
 * 여기서는 main.ts 가 popstate 와 화면 그리기를 제대로 이었는지(뒤로 가기 → 목록)를 jsdom 의 실제 history 로 확인한다.
 */
describe("머리글 로고(index.html)", () => {
  const brand = () => new DOMParser().parseFromString(indexHtml, "text/html").getElementById("brand");

  it("키보드·스크린 리더로 누를 수 있는 버튼이다", () => {
    // span 이면 Tab 으로 갈 수 없고 스크린 리더도 누를 수 있는 것으로 알리지 않는다
    expect(brand()?.tagName).toBe("BUTTON");
    // form 안에 들어가도 제출 버튼이 되지 않게 type 을 밝혀 둔다
    expect(brand()?.getAttribute("type")).toBe("button");
  });

  it("이름은 보이는 글자로 시작하고 목록이라는 뜻을 더한다", () => {
    // 음성 명령("타닥 라이브 눌러")은 보이는 글자로 찾으므로 이름 앞에 그대로 둔다(WCAG 2.5.3)
    expect(brand()?.getAttribute("aria-label")).toBe("타닥 라이브 목록");
  });
});

describe("앱 화면 기록", () => {
  const recordedCard = () => document.querySelector<HTMLButtonElement>("[data-recorded-id]");
  const button = (text: string) => [...document.querySelectorAll("button")].find((b) => b.textContent === text)!;
  /** 브라우저의 history.back 은 비동기라 popstate 를 기다린다. main.ts 의 처리기가 먼저 등록돼 있어 그 뒤에 풀린다. */
  const nextPopState = () => new Promise((resolve) => window.addEventListener("popstate", resolve, { once: true }));
  /** start() 가 돌려준 정리 함수. 테스트마다 처리기·타이머를 떼어 다음 테스트에 남지 않게 한다. */
  let stop: () => void = () => {};

  beforeEach(() => {
    document.body.innerHTML = '<button id="brand" type="button"></button><span id="header-actions"></span><main id="app"></main>';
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

  it("목록에서 로고를 누르면 목록을 새로 받는다", async () => {
    history.replaceState(null, "");
    stop = start();
    // 카드가 보이는 것만으로는 부족하다: 목록 상태는 모듈에 남아 앞 테스트의 목록이 곧바로 그려진다.
    // 첫 받기가 끝나기 전에 누르면 load() 가 "이미 받는 중"이라 건너뛰므로(앱에서도 맞는 동작), 첫 요청과 그 뒤 처리를 다 끝낸다.
    await vi.waitFor(() => expect(fetch).toHaveBeenCalledTimes(1));
    await new Promise((resolve) => setTimeout(resolve, 0)); // 가짜 fetch 는 바로 풀리므로 다음 매크로태스크면 load() 가 끝나 있다

    document.getElementById("brand")!.click();

    await vi.waitFor(() => expect(fetch).toHaveBeenCalledTimes(2));
  });

  it("다시 보기에서 로고를 누르면 목록으로 돌아간다(목록으로 버튼과 같은 길)", async () => {
    history.replaceState(null, "");
    stop = start();
    await vi.waitFor(() => expect(recordedCard()).not.toBeNull());
    recordedCard()!.click();
    expect(document.querySelector(".player-view")).not.toBeNull();

    const popped = nextPopState();
    document.getElementById("brand")!.click();
    await popped;

    expect(document.querySelector(".player-view")).toBeNull();
    expect(recordedCard()).not.toBeNull();
    // 새 기록을 쌓지 않고 되돌아갔으니 기록도 목록 상태다
    expect(history.state).toBeNull();
  });
});
