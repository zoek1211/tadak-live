import { describe, expect, it, vi } from "vitest";
import { openInApp, openInBrowser, ServerUnreachableError, type WebApi } from "../src/web";

/** 실제로 이동하거나 브라우저를 열지 않고 무엇을 불렀는지만 적어 두는 가짜. online 이 false 면 서버에 닿지 않는다. */
function fakeApi(online = true): WebApi & { browser: string[]; navigated: string[] } {
  const api = {
    browser: [] as string[],
    navigated: [] as string[],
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

// 플랫폼을 받지 않는다: 데스크톱도 휴대폰처럼 창 하나에서 이동한다(#117)
describe("openInApp(앱 창은 하나)", () => {
  it("새 창이나 브라우저를 열지 않고 같은 창에서 이동한다", async () => {
    const api = fakeApi();
    await openInApp("https://tadak.example.test/live/3", api);
    expect(api.navigated).toEqual(["https://tadak.example.test/live/3"]);
    expect(api.browser).toEqual([]);
  });

  it("웹 주소가 아니면 이동하지 않고 거부한다", async () => {
    const api = fakeApi();
    await expect(openInApp("javascript:alert(1)", api)).rejects.toThrow();
    expect(api.navigated).toEqual([]);
  });

  it("서버에 닿지 않으면 이동하지 않고 알려 준다(닿지 않는 주소로의 이동은 조용히 실패해 눌러도 반응이 없어 보인다)", async () => {
    const api = fakeApi(false);
    await expect(openInApp("https://tadak.example.test/live/3", api)).rejects.toBeInstanceOf(ServerUnreachableError);
    expect(api.navigated).toEqual([]);
  });

  it("연결을 확인하는 중에 다시 눌러도 확인과 이동은 한 번만 한다", async () => {
    let answer!: (online: boolean) => void;
    const api = fakeApi();
    api.reachable = vi.fn(() => new Promise<boolean>((resolve) => (answer = resolve)));

    const first = openInApp("https://tadak.example.test/live/3", api);
    const second = openInApp("https://tadak.example.test/live/3", api);
    answer(true);
    await Promise.all([first, second]);

    expect(api.reachable).toHaveBeenCalledTimes(1);
    expect(api.navigated).toEqual(["https://tadak.example.test/live/3"]);
  });

  it("확인이 끝나면(실패해도) 다시 열 수 있다", async () => {
    const api = fakeApi(false);
    await expect(openInApp("https://tadak.example.test/live/3", api)).rejects.toBeInstanceOf(ServerUnreachableError);
    api.reachable = async () => true;
    await openInApp("https://tadak.example.test/live/3", api);
    expect(api.navigated).toEqual(["https://tadak.example.test/live/3"]);
  });
});

describe("openInBrowser", () => {
  it("기본 브라우저로 열고 앱 창은 그대로 둔다", async () => {
    const api = fakeApi();
    await openInBrowser("https://tadak.example.test/live/3", api);
    expect(api.browser).toEqual(["https://tadak.example.test/live/3"]);
    expect(api.navigated).toEqual([]);
  });

  it("http(s) 주소가 아니면 열지 않는다", async () => {
    const api = fakeApi();
    await expect(openInBrowser("file:///etc/passwd", api)).rejects.toThrow();
    expect(api.browser).toEqual([]);
  });
});
