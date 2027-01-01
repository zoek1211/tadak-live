import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { sampleResponse } from "./fixtures";

/** 연결 테스트(#202): 플레이어에서 지우면 목록으로 돌아가고 사라지는지, 확인하지 못하면 버튼이 없는지 본다. */
const mocks = vi.hoisted(() => ({ invoke: vi.fn<(cmd: string, args?: unknown) => Promise<unknown>>() }));
vi.mock("@tauri-apps/api/core", async (importOriginal) => ({
  ...(await importOriginal<typeof import("@tauri-apps/api/core")>()),
  invoke: mocks.invoke,
}));

const { start } = await import("../src/main");

const card = (id: number) => document.querySelector<HTMLButtonElement>(`[data-recorded-id="${id}"]`);
const button = (text: string) => [...document.querySelectorAll("button")].find((b) => b.textContent === text);
let stop: () => void = () => {};

beforeEach(() => {
  document.body.innerHTML = '<button id="brand" type="button"></button><span id="header-actions"></span><main id="app"></main>';
  history.replaceState(null, "");
  vi.stubGlobal(
    "fetch",
    vi.fn(async () => new Response(JSON.stringify(sampleResponse), { headers: { "Content-Type": "application/json" } })),
  );
  mocks.invoke.mockReset();
});

afterEach(() => {
  stop();
  vi.unstubAllGlobals();
});

it("내 영상인지 확인하지 못하면 삭제가 없고 영상은 그대로 보인다", async () => {
  mocks.invoke.mockRejectedValue(new Error("offline"));
  stop = start();
  await vi.waitFor(() => expect(card(2)).not.toBeNull());
  card(2)!.click();
  await vi.waitFor(() => expect(mocks.invoke).toHaveBeenCalledWith("owns_recorded", { id: 2 }));
  await new Promise((resolve) => setTimeout(resolve));
  expect(button("삭제")).toBeUndefined();
  expect(document.querySelector("video")).not.toBeNull();
});

// 지운 id 는 모듈에 남으므로 이 테스트를 마지막에 둔다
it("지우면 목록으로 돌아가고, 늦게 온 옛 목록에도 다시 나타나지 않는다", async () => {
  mocks.invoke.mockImplementation(async (cmd) => cmd === "owns_recorded");
  stop = start();
  await vi.waitFor(() => expect(card(2)).not.toBeNull());
  card(2)!.click();
  await vi.waitFor(() => expect(button("삭제")).toBeDefined());

  button("삭제")!.click();
  button("지우기")!.click();

  await vi.waitFor(() => expect(document.querySelector(".player-view")).toBeNull());
  expect(mocks.invoke).toHaveBeenCalledWith("delete_recorded", { id: 2 });
  expect(card(2)).toBeNull();
  expect(history.state).toBeNull();

  // 가짜 서버는 여전히 지운 영상이 든 목록을 준다(지우기 전에 떠난 요청의 답과 같다)
  const calls = vi.mocked(fetch).mock.calls.length;
  window.dispatchEvent(new Event("focus"));
  await vi.waitFor(() => expect(vi.mocked(fetch).mock.calls.length).toBeGreaterThan(calls));
  await new Promise((resolve) => setTimeout(resolve, 20));
  expect(card(2)).toBeNull();
});
