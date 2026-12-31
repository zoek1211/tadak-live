import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import template from "../../src/main/resources/templates/live/new.html?raw"; // 서버의 불 피우기 화면을 글자로 읽는다

/**
 * 불 피우기 화면(live/new.html)이 방송 중에만 떠나기 전에 묻는지 본다(#117). 데스크톱 앱은 창이 하나라 뒤로 가기 한 번이면 방송이 끝난다.
 * 정말 떠나면 서버에 방송 종료를 알리는지(#193)도 함께 본다.
 * 확인 창 자체는 브라우저·앱(leave_confirm.rs)이 띄우므로, 여기서는 화면이 beforeunload 를 막는지와 앱이 묻는 tadakOnAir() 만 본다.
 */
type LiveWindow = Window & { tadakOnAir?: () => boolean; ICE_SERVERS?: unknown };

/**
 * 화면의 본문을 그리고 스크립트를 실행한다. 스크립트가 window 에 단 처리기는 cleanup 이 뗀다.
 * 템플릿을 글자로 읽어 th:if 가 처리되지 않으므로, 서버가 그 화면(client)에 그리지 않을 쪽을 직접 지운다.
 */
function openPage(client: "app" | "browser" = "app"): () => void {
  const page = new DOMParser().parseFromString(template, "text/html");
  const script = [...page.querySelectorAll("script")].map((s) => s.textContent ?? "").find((s) => s.includes("start-form"))!;
  page.querySelectorAll("script").forEach((s) => s.remove());
  document.body.innerHTML = page.body.innerHTML;
  document.getElementById(client === "app" ? "watch-link" : "copy-watch-url")!.remove();
  // 머리글(fragments/layout.html)의 로그아웃 폼. 조각이라 이 템플릿의 글자에는 없다
  document.body.insertAdjacentHTML("afterbegin", '<form method="post" action="/logout"></form>');
  const added: Array<[string, EventListener]> = [];
  const add = window.addEventListener.bind(window);
  vi.spyOn(window, "addEventListener").mockImplementation((type: string, listener: unknown) => {
    added.push([type, listener as EventListener]);
    add(type, listener as EventListener);
  });
  new Function(script)();
  return () => added.forEach(([type, listener]) => window.removeEventListener(type, listener));
}

/** 서버에 보낸 방송 종료 요청들(fetch 의 두 번째 인자). */
function endRequests(): RequestInit[] {
  return vi.mocked(fetch).mock.calls.filter(([url]) => url === "/live/7/end").map(([, init]) => init!);
}

/** 화면을 떠나려 할 때 확인을 요청하는가. */
function asksBeforeLeaving(): boolean {
  const event = new Event("beforeunload", { cancelable: true });
  window.dispatchEvent(event);
  return event.defaultPrevented;
}

describe("불 피우기 화면을 떠날 때", () => {
  let cleanup: () => void = () => {};
  const live = window as LiveWindow;
  const flush = () => new Promise((resolve) => setTimeout(resolve, 0));

  beforeEach(() => {
    vi.stubGlobal("isSecureContext", true);
    vi.stubGlobal("scrollTo", () => {}); // jsdom 에는 없다
    vi.stubGlobal("ResizeObserver", class { observe() {} }); // jsdom 에는 없다
    const stream = { getTracks: () => [], getVideoTracks: () => [] };
    vi.stubGlobal("navigator", { mediaDevices: { getUserMedia: async () => stream } });
    vi.stubGlobal("WebSocket", class { close() {} });
    vi.stubGlobal("fetch", vi.fn(async () => new Response(JSON.stringify({ id: 7 }))));
  });

  afterEach(() => {
    cleanup();
    delete live.tadakOnAir;
    vi.unstubAllGlobals();
    vi.restoreAllMocks();
  });

  async function goLive(client: "app" | "browser" = "app") {
    cleanup = openPage(client);
    await flush(); // 카메라 준비
    const form = document.getElementById("start-form") as HTMLFormElement;
    // 브라우저는 form.title 로 name="title" 입력 칸을 주지만 jsdom 은 title 속성(빈 글자)을 준다
    Object.defineProperty(form, "title", { value: form.querySelector('[name="title"]') });
    form.dispatchEvent(new Event("submit", { cancelable: true }));
    await flush();
  }

  it("방송 전에는 묻지 않는다", async () => {
    cleanup = openPage();
    await flush();
    expect(asksBeforeLeaving()).toBe(false);
    expect(live.tadakOnAir!()).toBe(false);
  });

  it("방송 중이면 묻는다", async () => {
    await goLive();
    expect(asksBeforeLeaving()).toBe(true);
    expect(live.tadakOnAir!()).toBe(true);
  });

  it("불을 끈 뒤에는 묻지 않는다", async () => {
    await goLive();
    document.getElementById("end-button")!.click();
    await flush();
    expect(asksBeforeLeaving()).toBe(false);
    expect(live.tadakOnAir!()).toBe(false);
  });

  it("방송 중에 정말 떠나면 유예 시간을 기다리지 않게 종료를 알리고, 되살아나도 끝난 화면이다(#193)", async () => {
    await goLive();
    window.dispatchEvent(new Event("pagehide"));
    expect(endRequests()).toHaveLength(1);
    expect(endRequests()[0]).toMatchObject({ method: "POST", keepalive: true });
    expect(live.tadakOnAir!()).toBe(false);
    expect(document.getElementById("ended")!.hidden).toBe(false);
    window.dispatchEvent(new Event("pagehide")); // 되살아난 화면을 다시 떠나도 또 보내지 않는다
    expect(endRequests()).toHaveLength(1);
  });

  it("브라우저에서는 시청 화면 링크를 채우고, 불 끄기도 동작한다", async () => {
    await goLive("browser");
    expect(document.getElementById("watch-link")!.getAttribute("href")).toBe("/live/7");
    document.getElementById("end-button")!.click();
    expect(endRequests()).toHaveLength(1);
  });

  /** 로그아웃 버튼을 누른다. 확인 창의 답은 answer. 폼이 실제로 제출된 횟수를 세는 가짜를 돌려준다. */
  async function logOut(answer: boolean) {
    const confirm = vi.fn(() => answer);
    vi.stubGlobal("confirm", confirm);
    const submit = vi.spyOn(HTMLFormElement.prototype, "submit").mockImplementation(() => {
      expect(endRequests()).toHaveLength(1); // 로그인이 살아 있을 때 종료부터 보냈어야 한다
    });
    const event = new Event("submit", { cancelable: true });
    document.querySelector('form[action="/logout"]')!.dispatchEvent(event);
    await flush();
    return { confirm, submit, prevented: event.defaultPrevented };
  }

  it("방송 중 로그아웃하면 묻고, 방송을 끝낸 다음 로그아웃한다", async () => {
    await goLive();
    const { submit } = await logOut(true);
    expect(submit).toHaveBeenCalledTimes(1);
    expect(asksBeforeLeaving()).toBe(false); // 두 번 묻지 않는다
  });

  it("종료 응답이 온 뒤에야 로그아웃한다", async () => {
    await goLive();
    let answer: (response: Response) => void = () => {};
    vi.mocked(fetch).mockImplementationOnce(() => new Promise((resolve) => { answer = resolve; }));
    const { submit } = await logOut(true);
    expect(submit).not.toHaveBeenCalled(); // 요청만 보내고 바로 로그아웃하면 종료가 거절될 수 있다
    answer(new Response());
    await flush();
    expect(submit).toHaveBeenCalledTimes(1);
  });

  it("종료 응답이 오지 않아도 3초 뒤에는 로그아웃한다", async () => {
    await goLive();
    vi.mocked(fetch).mockImplementationOnce(() => new Promise(() => {}));
    vi.useFakeTimers();
    try {
      const pending = logOut(true); // 안의 flush 도 가짜 시계를 쓰므로 시간을 흘려 준다
      await vi.advanceTimersByTimeAsync(2900);
      const { submit } = await pending;
      expect(submit).not.toHaveBeenCalled();
      await vi.advanceTimersByTimeAsync(200);
      expect(submit).toHaveBeenCalledTimes(1);
    } finally {
      vi.useRealTimers();
    }
  });

  it("로그아웃을 취소하면 방송도 로그인도 그대로다", async () => {
    await goLive();
    const { submit } = await logOut(false);
    expect(submit).not.toHaveBeenCalled();
    expect(endRequests()).toHaveLength(0);
    expect(live.tadakOnAir!()).toBe(true);
  });

  it("방송 전의 로그아웃은 막지도 묻지도 않는다", async () => {
    cleanup = openPage();
    await flush();
    const { confirm, prevented } = await logOut(true);
    expect(confirm).not.toHaveBeenCalled();
    expect(prevented).toBe(false);
  });

  it("떠날지 묻기만 했을 때는 종료를 알리지 않는다: 머무르기를 고를 수 있다", async () => {
    await goLive();
    asksBeforeLeaving();
    expect(endRequests()).toHaveLength(0);
    expect(live.tadakOnAir!()).toBe(true);
  });

  it("방송 전에 떠나면 아무것도 보내지 않는다", async () => {
    cleanup = openPage();
    await flush();
    window.dispatchEvent(new Event("pagehide"));
    expect(endRequests()).toHaveLength(0);
  });

  it("불을 끈 뒤에 떠나면 종료를 또 보내지 않는다", async () => {
    await goLive();
    document.getElementById("end-button")!.click();
    await flush();
    window.dispatchEvent(new Event("pagehide"));
    expect(endRequests()).toHaveLength(1); // 불 끄기 버튼이 보낸 것 하나뿐
  });
});

describe("앱에서 시청 주소를 복사할 때(#193)", () => {
  let cleanup: () => void = () => {};
  const flush = () => new Promise((resolve) => setTimeout(resolve, 0));

  afterEach(() => {
    cleanup();
    vi.unstubAllGlobals();
    vi.restoreAllMocks();
  });

  /** 방송을 켜고 복사 버튼을 누른다. writeText 는 클립보드 쓰기를 대신한다. */
  async function copyWith(writeText: (text: string) => Promise<void>) {
    vi.stubGlobal("isSecureContext", true);
    vi.stubGlobal("scrollTo", () => {}); // jsdom 에는 없다
    vi.stubGlobal("ResizeObserver", class { observe() {} }); // jsdom 에는 없다
    const stream = { getTracks: () => [], getVideoTracks: () => [] };
    vi.stubGlobal("navigator", { mediaDevices: { getUserMedia: async () => stream }, clipboard: { writeText } });
    vi.stubGlobal("WebSocket", class { close() {} });
    vi.stubGlobal("fetch", vi.fn(async () => new Response(JSON.stringify({ id: 7 }))));
    cleanup = openPage();
    await flush();
    const form = document.getElementById("start-form") as HTMLFormElement;
    Object.defineProperty(form, "title", { value: form.querySelector('[name="title"]') });
    form.dispatchEvent(new Event("submit", { cancelable: true }));
    await flush();
    document.getElementById("copy-watch-url")!.click();
    await flush();
  }

  it("시청 화면의 절대 주소를 복사하고 알린다", async () => {
    const writeText = vi.fn(async () => {});
    await copyWith(writeText);
    expect(writeText).toHaveBeenCalledWith(location.origin + "/live/7");
    expect(document.getElementById("copy-result")!.textContent).toContain("복사했어요");
    expect(endRequests()).toHaveLength(0);
  });

  it("복사하지 못하면 직접 옮길 수 있게 주소를 보여 준다", async () => {
    await copyWith(async () => { throw new Error("막힘"); });
    expect(document.getElementById("copy-result")!.textContent).toContain(location.origin + "/live/7");
  });
});
