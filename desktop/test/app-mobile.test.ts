import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { sampleResponse } from "./fixtures";

/**
 * 연결 테스트(앱 안): main.ts 가 웹 화면으로 가기 전에 앱 표시 User-Agent(#110)를 기다리되,
 * 실패하거나 끝나지 않아도 이동은 막지 않는지 확인한다. app.test.ts 는 jsdom(Tauri 밖)이라 이 경로를 지나지 않는다.
 * 데스크톱도 같은 길이다(#117). vi.mock 은 파일 전체에 걸리므로 다른 연결 테스트와 파일을 나눈다.
 */
const mocks = vi.hoisted(() => ({
  currentPlatform: vi.fn<() => "ios" | "android" | "desktop">(),
  applyAppUserAgent: vi.fn<() => Promise<void>>(),
  openInApp: vi.fn<(url: string) => Promise<void>>(),
  openInBrowser: vi.fn<(url: string) => Promise<void>>(),
}));

vi.mock("../src/platform", async (importOriginal) => ({
  ...(await importOriginal<typeof import("../src/platform")>()),
  currentPlatform: mocks.currentPlatform,
  applyAppUserAgent: mocks.applyAppUserAgent,
}));

vi.mock("../src/web", async (importOriginal) => ({
  ...(await importOriginal<typeof import("../src/web")>()),
  openInApp: mocks.openInApp,
  openInBrowser: mocks.openInBrowser,
}));

// 가짜를 등록한 뒤에 불러와야 main.ts 가 가짜 platform·web 을 쓴다(vi.mock 은 위로 끌어올려진다)
const { start, USER_AGENT_WAIT_MS } = await import("../src/main");

describe("앱 안 웹 화면 열기와 앱 표시 User-Agent", () => {
  const liveCard = () => document.querySelector<HTMLButtonElement>("[data-live-id]");
  const recordedCard = () => document.querySelector<HTMLButtonElement>("[data-recorded-id]");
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
    mocks.openInBrowser.mockReset().mockResolvedValue(undefined);
    mocks.applyAppUserAgent.mockReset();
    mocks.currentPlatform.mockReset().mockReturnValue("ios");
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

  it.each(["ios", "desktop"] as const)("%s: 서버 연결을 확인하는 동안 여는 중이라고 알린다", async (platform) => {
    mocks.currentPlatform.mockReturnValue(platform);
    mocks.applyAppUserAgent.mockResolvedValue(undefined);
    stop = start();
    await vi.waitFor(() => expect(liveCard()).not.toBeNull());

    liveCard()!.click();

    expect(document.querySelector("[data-app-notice]")?.textContent).toBe("화면을 여는 중이에요…");
  });

  // 데스크톱: 표시가 없으면 서버가 브라우저로 보고 "앱 목록으로" 막대를 그리지 않는다. 창이 하나라 돌아갈 길이 안 보이게 된다(#117)
  it("데스크톱에서 UA 를 붙이지 못하면 앱 창은 두고 기본 브라우저로 열며 알린다", async () => {
    vi.spyOn(console, "warn").mockImplementation(() => {});
    mocks.currentPlatform.mockReturnValue("desktop");
    mocks.applyAppUserAgent.mockRejectedValue("SetUserAgent 실패");
    stop = start();
    await vi.waitFor(() => expect(liveCard()).not.toBeNull());

    liveCard()!.click();

    await vi.waitFor(() => expect(mocks.openInBrowser).toHaveBeenCalledWith(sampleResponse.live[0].watchUrl));
    expect(mocks.openInApp).not.toHaveBeenCalled();
    await vi.waitFor(() => expect(document.querySelector("[data-app-notice]")?.textContent).toContain("브라우저로 열었어요"));
  });

  it("데스크톱에서 UA 붙이기가 끝나지 않으면 브라우저로 열고, 늦게라도 붙으면 다음부터 앱에서 연다", async () => {
    vi.useFakeTimers({ toFake: ["setTimeout"] });
    mocks.currentPlatform.mockReturnValue("desktop");
    let finish!: () => void;
    mocks.applyAppUserAgent.mockReturnValue(new Promise<void>((resolve) => (finish = resolve)));
    stop = start();
    await vi.waitFor(() => expect(liveCard()).not.toBeNull());

    liveCard()!.click();
    await vi.advanceTimersByTimeAsync(USER_AGENT_WAIT_MS);
    expect(mocks.openInBrowser).toHaveBeenCalledTimes(1);

    finish();
    await vi.advanceTimersByTimeAsync(0);
    liveCard()!.click();
    await vi.advanceTimersByTimeAsync(0);
    expect(mocks.openInApp).toHaveBeenCalledTimes(1);
    expect(mocks.openInBrowser).toHaveBeenCalledTimes(1);
  });

  it.each(["ios", "desktop"] as const)("%s: 다시 보기는 웹 화면을 열지 않고 앱에서 연다", async (platform) => {
    mocks.currentPlatform.mockReturnValue(platform);
    mocks.applyAppUserAgent.mockResolvedValue(undefined);
    stop = start();
    await vi.waitFor(() => expect(recordedCard()).not.toBeNull());

    recordedCard()!.click();
    await flush();

    expect(document.querySelector(".player-view .comments")).not.toBeNull();
    expect(mocks.openInApp).not.toHaveBeenCalled();
  });

  // Android 는 앱 화면에서 로그인한 일을 아직 할 수 없다(#99)
  it("Android 에서 다시 보기를 누르면 댓글·수정이 되는 웹 화면을 바로 연다", async () => {
    mocks.currentPlatform.mockReturnValue("android");
    mocks.applyAppUserAgent.mockResolvedValue(undefined);
    stop = start();
    await vi.waitFor(() => expect(recordedCard()).not.toBeNull());

    recordedCard()!.click();

    await vi.waitFor(() => expect(mocks.openInApp).toHaveBeenCalledWith(sampleResponse.recorded[0].watchUrl));
    expect(document.querySelector(".player-view")).toBeNull();
    expect(history.state).toBeNull(); // 뒤로 가면 플레이어가 아니라 목록이 나온다
  });

  it("휴대폰은 UA 를 붙이지 못해도 웹 화면으로 이동한다", async () => {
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
