import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { sampleResponse } from "./fixtures";

/** 연결 테스트(#202): 플레이어에서 지우면 목록으로 돌아가고 사라지는지, 확인하지 못하면 버튼이 없는지 본다. */
const mocks = vi.hoisted(() => ({ invoke: vi.fn<(cmd: string, args?: unknown) => Promise<unknown>>() }));
vi.mock("@tauri-apps/api/core", async (importOriginal) => ({
  ...(await importOriginal<typeof import("@tauri-apps/api/core")>()),
  invoke: mocks.invoke,
}));

let start: typeof import("../src/main").start;

const card = (id: number) => document.querySelector<HTMLButtonElement>(`[data-recorded-id="${id}"]`);
const button = (text: string) => [...document.querySelectorAll("button")].find((b) => b.textContent === text);
let stop: () => void = () => {};

beforeEach(async () => {
  // 지운 id 와 목록은 main.ts 에 남는다. 테스트마다 새로 불러와 서로 영향을 주지 않게 한다
  vi.resetModules();
  ({ start } = await import("../src/main"));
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

it("웹에서 로그인하고 뒤로 가기로 돌아오면(페이지가 되살아남) 삭제가 나타난다", async () => {
  mocks.invoke.mockResolvedValue(false);
  stop = start();
  await vi.waitFor(() => expect(card(2)).not.toBeNull());
  card(2)!.click();
  await vi.waitFor(() => expect(mocks.invoke).toHaveBeenCalledWith("owns_recorded", { id: 2 }));
  const video = document.querySelector("video");

  mocks.invoke.mockResolvedValue(true);
  window.dispatchEvent(Object.assign(new Event("pageshow"), { persisted: true }));

  await vi.waitFor(() => expect(button("삭제")).toBeDefined());
  expect(document.querySelector("video")).toBe(video); // 재생이 끊기지 않는다
});

/** 2번 영상의 삭제를 시작하고, 서버의 답을 대신 끝내는 함수를 돌려준다. */
async function startDeleting(): Promise<() => void> {
  let finish!: () => void;
  const answer = new Promise<void>((resolve) => (finish = resolve));
  mocks.invoke.mockImplementation(async (cmd) => (cmd === "delete_recorded" ? answer : cmd === "owns_recorded"));
  stop = start();
  await vi.waitFor(() => expect(card(2)).not.toBeNull());
  card(2)!.click();
  await vi.waitFor(() => expect(button("삭제")).toBeDefined());
  button("삭제")!.click();
  button("지우기")!.click();
  return finish;
}

it("답을 기다리는 사이 목록으로 갔으면 목록에서 사라진다", async () => {
  const finish = await startDeleting();
  button("목록으로")!.click();
  await vi.waitFor(() => expect(card(2)).not.toBeNull());

  finish();

  await vi.waitFor(() => expect(card(2)).toBeNull());
  expect(card(1)).not.toBeNull();
});

it("답을 기다리는 사이 다른 영상을 열었으면 그 영상을 닫지 않는다", async () => {
  const finish = await startDeleting();
  button("목록으로")!.click();
  await vi.waitFor(() => expect(card(1)).not.toBeNull());
  card(1)!.click();
  const video = document.querySelector("video");

  finish();

  await vi.waitFor(() => expect(document.querySelector("[data-app-notice]")?.textContent).toBe("다시 보기를 지웠어요."));
  await new Promise((resolve) => setTimeout(resolve, 20)); // 잘못 불린 뒤로 가기가 있다면 popstate 가 올 시간
  expect(document.querySelector("video")).toBe(video);
  expect(history.state).toEqual({ view: "player", id: 1 });
});
