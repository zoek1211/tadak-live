import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { sampleResponse } from "./fixtures";

/**
 * 연결 테스트: main.ts 가 로그인 확인 결과로 머리글을 다시 그리는지, 확인이 늦어도 목록이 막히지 않는지 본다(#170).
 * invoke 를 가짜로 바꾸는 vi.mock 이 파일 전체에 걸리므로 app.test.ts 와 나눈다.
 */
const mocks = vi.hoisted(() => ({ invoke: vi.fn<(cmd: string) => Promise<unknown>>() }));
vi.mock("@tauri-apps/api/core", async (importOriginal) => ({
  ...(await importOriginal<typeof import("@tauri-apps/api/core")>()),
  invoke: mocks.invoke,
}));

const { start } = await import("../src/main");

const menu = () => [...document.querySelectorAll("#header-actions button")].map((b) => b.textContent);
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

it("로그인 상태가 바뀐 뒤 앱이 다시 앞으로 오면 머리글이 바뀐다", async () => {
  mocks.invoke.mockResolvedValue(false);
  stop = start();
  expect(menu()).toEqual(["불 피우기", "영상 올리기", "로그인", "회원가입"]);

  mocks.invoke.mockResolvedValue(true); // 로그인됨
  window.dispatchEvent(new Event("focus"));
  await vi.waitFor(() => expect(menu()).toEqual(["불 피우기", "영상 올리기", "내 계정"]));

  mocks.invoke.mockResolvedValue(false); // 로그아웃되거나 세션이 끝남
  window.dispatchEvent(new Event("focus"));
  await vi.waitFor(() => expect(menu()).toEqual(["불 피우기", "영상 올리기", "로그인", "회원가입"]));
});

it("로그인 확인이 끝나지 않아도 목록은 보이고 머리글은 로그인·회원가입이다", async () => {
  mocks.invoke.mockReturnValue(new Promise(() => {}));
  stop = start();
  await vi.waitFor(() => expect(document.querySelector("[data-recorded-id]")).not.toBeNull());
  expect(menu()).toEqual(["불 피우기", "영상 올리기", "로그인", "회원가입"]);
});

it("웹 화면에서 로그인하고 뒤로 가기로 돌아오면(페이지가 되살아남) 머리글이 바뀐다", async () => {
  mocks.invoke.mockResolvedValue(false);
  stop = start();
  mocks.invoke.mockResolvedValue(true);
  // 되살아난 페이지는 start() 를 다시 거치지 않는다. jsdom 에는 PageTransitionEvent 가 없어 persisted 만 붙인다
  window.dispatchEvent(Object.assign(new Event("pageshow"), { persisted: true }));
  await vi.waitFor(() => expect(menu()).toEqual(["불 피우기", "영상 올리기", "내 계정"]));
});
