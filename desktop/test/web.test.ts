import { describe, expect, it, vi } from "vitest";
import { openInApp, ServerUnreachableError, windowLabel, type WindowApi } from "../src/web";

function fakeApi(existing: string[] = [], online = true): WindowApi & { created: unknown[]; focused: string[]; browser: string[]; navigated: string[] } {
  const api = {
    created: [] as unknown[],
    focused: [] as string[],
    browser: [] as string[],
    navigated: [] as string[],
    async exists(label: string) {
      return existing.includes(label);
    },
    async focus(label: string) {
      api.focused.push(label);
    },
    async create(label: string, url: string, title: string) {
      api.created.push({ label, url, title });
    },
    async openInBrowser(url: string) {
      api.browser.push(url);
    },
    navigate(url: string) {
      api.navigated.push(url);
    },
    async reachable() {
      return online;
    },
  };
  return api;
}

describe("openInApp 모바일(창이 하나)", () => {
  it.each(["ios", "android"] as const)("%s 는 새 창을 만들지 않고 같은 창에서 이동한다", async (os) => {
    const api = fakeApi();
    await openInApp("https://tadak.example.test/live/3", "저녁 산책 라이브", api, os);
    expect(api.navigated).toEqual(["https://tadak.example.test/live/3"]);
    expect(api.created).toEqual([]);
    expect(api.browser).toEqual([]);
  });

  it("웹 주소가 아니면 이동하지 않고 거부한다", async () => {
    const api = fakeApi();
    await expect(openInApp("javascript:alert(1)", "x", api, "ios")).rejects.toThrow();
    expect(api.navigated).toEqual([]);
  });

  it("서버에 닿지 않으면 이동하지 않고 알려 준다(닿지 않는 주소로의 이동은 조용히 실패해 눌러도 반응이 없어 보인다)", async () => {
    const api = fakeApi([], false);
    await expect(openInApp("https://tadak.example.test/live/3", "x", api, "ios")).rejects.toBeInstanceOf(ServerUnreachableError);
    expect(api.navigated).toEqual([]);
  });

  it("연결을 확인하는 중에 다시 눌러도 확인과 이동은 한 번만 한다", async () => {
    let answer!: (online: boolean) => void;
    const api = fakeApi();
    api.reachable = vi.fn(() => new Promise<boolean>((resolve) => (answer = resolve)));

    const first = openInApp("https://tadak.example.test/live/3", "x", api, "ios");
    const second = openInApp("https://tadak.example.test/live/3", "x", api, "ios");
    answer(true);
    await Promise.all([first, second]);

    expect(api.reachable).toHaveBeenCalledTimes(1);
    expect(api.navigated).toEqual(["https://tadak.example.test/live/3"]);
  });

  it("확인이 끝나면(실패해도) 다시 열 수 있다", async () => {
    const api = fakeApi([], false);
    await expect(openInApp("https://tadak.example.test/live/3", "x", api, "ios")).rejects.toBeInstanceOf(ServerUnreachableError);
    api.reachable = async () => true;
    await openInApp("https://tadak.example.test/live/3", "x", api, "ios");
    expect(api.navigated).toEqual(["https://tadak.example.test/live/3"]);
  });

  it("데스크톱은 같은 창 이동을 쓰지 않는다", async () => {
    const api = fakeApi();
    await openInApp("https://tadak.example.test/live/3", "저녁 산책 라이브", api, "desktop");
    expect(api.navigated).toEqual([]);
    expect(api.created).toHaveLength(1);
  });
});

describe("windowLabel", () => {
  it("웹 주소의 경로로 창 이름을 만든다(같은 화면은 같은 창)", () => {
    expect(windowLabel("https://tadak.example.test/live/3")).toBe("web-live-3");
    expect(windowLabel("https://tadak.example.test/broadcasts/12")).toBe("web-broadcasts-12");
    expect(windowLabel("https://tadak.example.test/")).toBe("web-home");
  });
});

describe("openInApp", () => {
  it("처음 여는 화면이면 앱 안 새 창을 만든다", async () => {
    const api = fakeApi();
    await openInApp("https://tadak.example.test/live/3", "저녁 산책 라이브", api);
    expect(api.created).toEqual([
      { label: "web-live-3", url: "https://tadak.example.test/live/3", title: "저녁 산책 라이브 · 타닥 라이브" },
    ]);
  });

  it("이미 열린 화면이면 새로 만들지 않고 그 창을 앞으로 가져온다", async () => {
    const api = fakeApi(["web-live-3"]);
    await openInApp("https://tadak.example.test/live/3", "저녁 산책 라이브", api);
    expect(api.created).toEqual([]);
    expect(api.focused).toEqual(["web-live-3"]);
  });

  it("앱 안 창을 만들지 못하면 기본 브라우저로 연다", async () => {
    const api = fakeApi();
    api.create = vi.fn(async () => {
      throw new Error("not allowed");
    });
    await openInApp("https://tadak.example.test/live/3", "라이브", api);
    expect(api.browser).toEqual(["https://tadak.example.test/live/3"]);
  });

  it("http(s) 주소가 아니면 열지 않는다", async () => {
    const api = fakeApi();
    await expect(openInApp("javascript:alert(1)", "x", api)).rejects.toThrow();
    expect(api.created).toEqual([]);
    expect(api.browser).toEqual([]);
  });
});
