import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import template from "../../src/main/resources/templates/live/new.html?raw"; // 서버의 불 피우기 화면을 글자로 읽는다

/**
 * 불 피우기 화면(live/new.html)이 방송 중에만 떠나기 전에 묻는지 본다(#117). 데스크톱 앱은 창이 하나라 뒤로 가기 한 번이면 방송이 끝난다.
 * 확인 창 자체는 브라우저·앱(leave_confirm.rs)이 띄우므로, 여기서는 화면이 beforeunload 를 막는지와 앱이 묻는 tadakOnAir() 만 본다.
 */
type LiveWindow = Window & { tadakOnAir?: () => boolean; ICE_SERVERS?: unknown };

/** 화면의 본문을 그리고 스크립트를 실행한다. 스크립트가 window 에 단 처리기는 cleanup 이 뗀다. */
function openPage(): () => void {
  const page = new DOMParser().parseFromString(template, "text/html");
  const script = [...page.querySelectorAll("script")].map((s) => s.textContent ?? "").find((s) => s.includes("start-form"))!;
  page.querySelectorAll("script").forEach((s) => s.remove());
  document.body.innerHTML = page.body.innerHTML;
  const added: Array<[string, EventListener]> = [];
  const add = window.addEventListener.bind(window);
  vi.spyOn(window, "addEventListener").mockImplementation((type: string, listener: unknown) => {
    added.push([type, listener as EventListener]);
    add(type, listener as EventListener);
  });
  new Function(script)();
  return () => added.forEach(([type, listener]) => window.removeEventListener(type, listener));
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

  async function goLive() {
    cleanup = openPage();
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
});
