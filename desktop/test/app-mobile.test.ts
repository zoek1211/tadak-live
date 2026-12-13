import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { sampleResponse } from "./fixtures";

/**
 * 연결 테스트(모바일): main.ts 가 웹 화면으로 가기 전에 앱 표시 User-Agent(#110)를 기다리되,
 * 실패하거나 끝나지 않아도 이동은 막지 않는지 확인한다. app.test.ts 는 jsdom(=desktop)이라 이 경로를 지나지 않는다.
 * vi.mock 은 파일 전체에 걸리므로 데스크톱 연결 테스트와 파일을 나눈다.
 */
const mocks = vi.hoisted(() => ({
  applyAppUserAgent: vi.fn<() => Promise<void>>(),
  openInApp: vi.fn<(url: string, title: string) => Promise<void>>(),
}));

vi.mock("../src/platform", async (importOriginal) => ({
  ...(await importOriginal<typeof import("../src/platform")>()),
  currentPlatform: () => "ios",
  applyAppUserAgent: mocks.applyAppUserAgent,
}));

vi.mock("../src/web", async (importOriginal) => ({
  ...(await importOriginal<typeof import("../src/web")>()),
  openInApp: mocks.openInApp,
}));

// 가짜를 등록한 뒤에 불러와야 main.ts 가 가짜 platform·web 을 쓴다(vi.mock 은 위로 끌어올려진다)
const { start, USER_AGENT_WAIT_MS } = await import("../src/main");

describe("모바일 웹 화면 열기와 앱 표시 User-Agent", () => {
  const liveCard = () => document.querySelector<HTMLButtonElement>("[data-live-id]");
  /** 대기 중인 promise 처리(then 사슬)를 끝까지 돌린다. 이동이 "아직 안 됐다"를 확인할 때 쓴다. */
  const flush = () => new Promise((resolve) => setTimeout(resolve, 0));
  let stop: () => void = () => {};

  beforeEach(() => {
    document.body.innerHTML = '<button id="brand" type="button"></button><span id="header-actions"></span><main id="app"></main>';
    history.replaceState(null, "");
    vi.stubGlobal(
      "fetch",
      vi.fn(async () => new Response(JSON.stringify(sampleResponse), { headers: { "Content-Type": "application/json" } })),
    );
    mocks.openInApp.mockReset().mockResolvedValue(undefined);
    mocks.applyAppUserAgent.mockReset();
  });

  afterEach(() => {
    stop();
    vi.useRealTimers();
    vi.unstubAllGlobals();
    vi.restoreAllMocks();
  });

  it("UA 를 붙이기 전에는 이동하지 않고, 붙인 뒤에 이동한다", async () => {
    let finish!: () => void;
    mocks.applyAppUserAgent.mockReturnValue(new Promise<void>((resolve) => (finish = resolve)));
    stop = start();
    await vi.waitFor(() => expect(liveCard()).not.toBeNull());

    liveCard()!.click();
    await flush();
    expect(mocks.openInApp).not.toHaveBeenCalled();

    finish();
    await vi.waitFor(() => expect(mocks.openInApp).toHaveBeenCalledTimes(1));
    expect(mocks.openInApp.mock.calls[0][0]).toBe(sampleResponse.live[0].watchUrl);
  });

  it("UA 를 붙이지 못해도 웹 화면으로 이동한다", async () => {
    vi.spyOn(console, "warn").mockImplementation(() => {});
    mocks.applyAppUserAgent.mockRejectedValue("Android 는 아직 지원하지 않습니다");
    stop = start();
    await vi.waitFor(() => expect(liveCard()).not.toBeNull());

    liveCard()!.click();

    await vi.waitFor(() => expect(mocks.openInApp).toHaveBeenCalledTimes(1));
    expect(console.warn).toHaveBeenCalled();
  });

  it("UA 붙이기가 끝나지 않아도 정해 둔 시간이 지나면 이동한다", async () => {
    // setTimeout 만 가짜로: 목록 새로 고침(setInterval)은 그대로 둔다
    vi.useFakeTimers({ toFake: ["setTimeout"] });
    mocks.applyAppUserAgent.mockReturnValue(new Promise<void>(() => {}));
    stop = start();
    await vi.waitFor(() => expect(liveCard()).not.toBeNull());

    liveCard()!.click();
    await vi.advanceTimersByTimeAsync(0);
    expect(mocks.openInApp).not.toHaveBeenCalled();

    await vi.advanceTimersByTimeAsync(USER_AGENT_WAIT_MS);
    expect(mocks.openInApp).toHaveBeenCalledTimes(1);
  });
});
