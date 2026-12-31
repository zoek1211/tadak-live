import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import template from "../../src/main/resources/templates/live/new.html?raw"; // 서버의 불 피우기 화면을 글자로 읽는다

/** 불 피우기 화면(live/new.html)이 방송 중에 시청자의 이야기를 보여 주는지 본다(#196). */
describe("불 피우기 화면의 이야기", () => {
  /** 서버가 돌려줄 이야기 목록. 테스트가 바꿔 끼운다. */
  let comments: unknown[] = [];
  let commentsStatus = 200;
  /** true 면 이야기 요청이 끝나지 않는다. 화면이 끊으면(abort) 그때 실패한다. */
  let hang = false;
  /** 목록 크기가 바뀌었다고 알린다(화면 회전). */
  let resized: () => void = () => {};
  const added: Array<[string, EventListener]> = [];

  const comment = (id: number, body: string, extra = {}) => ({
    id, authorNickname: "시청자", body, createdAt: "2026-12-31T03:05:00Z", updatedAt: null, mine: false, ...extra,
  });
  const section = () => document.getElementById("live-comments")!;
  const bodies = () => [...section().querySelectorAll(".comment-body")].map((p) => p.textContent);
  /** 이야기 목록을 읽은 횟수. */
  const reads = () => vi.mocked(fetch).mock.calls.filter(([url]) => url === "/live/7/comments").length;

  beforeEach(() => {
    vi.useFakeTimers();
    comments = [];
    commentsStatus = 200;
    hang = false;
    vi.stubGlobal("ResizeObserver", class {
      constructor(callback: () => void) { resized = callback; }
      observe() {}
    });
    vi.stubGlobal("isSecureContext", true);
    vi.stubGlobal("scrollTo", vi.fn()); // jsdom 에는 없다
    const stream = { getTracks: () => [], getVideoTracks: () => [] };
    vi.stubGlobal("navigator", { mediaDevices: { getUserMedia: async () => stream } });
    vi.stubGlobal("WebSocket", class { close() {} });
    vi.stubGlobal("fetch", vi.fn(async (url: string, init?: RequestInit) => {
      if (!url.endsWith("/comments")) return new Response(JSON.stringify({ id: 7 }));
      if (hang) return new Promise<Response>((_, reject) => init!.signal!.addEventListener("abort", () => reject(new Error("abort"))));
      return new Response(JSON.stringify(comments), { status: commentsStatus });
    }));
  });

  afterEach(() => {
    // 스크립트가 window 에 단 처리기를 떼어 다음 테스트로 새지 않게 한다
    added.splice(0).forEach(([type, listener]) => window.removeEventListener(type, listener));
    vi.useRealTimers();
    vi.unstubAllGlobals();
    vi.restoreAllMocks();
  });

  /** 화면의 본문을 그리고 스크립트를 실행한다. */
  async function openPage() {
    const page = new DOMParser().parseFromString(template, "text/html");
    const script = [...page.querySelectorAll("script")].map((s) => s.textContent ?? "").find((s) => s.includes("start-form"))!;
    page.querySelectorAll("script").forEach((s) => s.remove());
    document.body.innerHTML = page.body.innerHTML;
    const add = window.addEventListener.bind(window);
    vi.spyOn(window, "addEventListener").mockImplementation((type: string, listener: unknown) => {
      added.push([type, listener as EventListener]);
      add(type, listener as EventListener);
    });
    new Function(script)();
    await vi.advanceTimersByTimeAsync(0); // 카메라 준비
  }

  async function goLive() {
    await openPage();
    const form = document.getElementById("start-form") as HTMLFormElement;
    // 브라우저는 form.title 로 name="title" 입력 칸을 주지만 jsdom 은 title 속성(빈 글자)을 준다
    Object.defineProperty(form, "title", { value: form.querySelector('[name="title"]') });
    form.dispatchEvent(new Event("submit", { cancelable: true }));
    await vi.advanceTimersByTimeAsync(0);
  }

  it("방송 전에는 숨기고 읽지 않는다", async () => {
    await openPage();
    await vi.advanceTimersByTimeAsync(10_000);
    expect(section().hidden).toBe(true);
    expect(reads()).toBe(0);
  });

  it("방송을 시작하면 보이고 5초마다 새 이야기가 온다", async () => {
    await goLive();
    expect(section().hidden).toBe(false);
    expect(window.scrollTo).toHaveBeenCalledOnce(); // 이야기가 보이는 자리로 한 번만 내린다
    expect(section().querySelector<HTMLElement>(".comment-empty")!.hidden).toBe(false);

    comments = [comment(1, "안녕"), comment(2, "따뜻해요", { updatedAt: "2026-12-31T03:06:00Z" })];
    await vi.advanceTimersByTimeAsync(5000);

    expect(bodies()).toEqual(["안녕", "따뜻해요"]);
    expect(section().querySelector(".comment-count")!.textContent).toBe("2");
    expect(section().querySelector<HTMLElement>(".comment-empty")!.hidden).toBe(true);
    const times = [...section().querySelectorAll("time")].map((t) => t.textContent);
    expect(times).toEqual(["2026-12-31 12:05", "2026-12-31 12:05 (수정됨 · 12:06)"]);
  });

  it("이야기 속 태그를 글자로만 보여 준다", async () => {
    comments = [comment(1, "<img src=x onerror=alert(1)>", { authorNickname: "<b>나</b>" })];
    await goLive();
    expect(bodies()).toEqual(["<img src=x onerror=alert(1)>"]);
    expect(section().querySelector("img, b")).toBeNull();
  });

  it("한 번 읽지 못해도 다음 차례에 다시 읽는다", async () => {
    commentsStatus = 503;
    await goLive();
    commentsStatus = 200;
    comments = [comment(1, "안녕")];
    await vi.advanceTimersByTimeAsync(5000);
    expect(bodies()).toEqual(["안녕"]);
  });

  it("맨 아래를 보던 중이면 새 이야기를 따라가고, 올려 읽던 중이면 자리를 지킨다", async () => {
    comments = [comment(1, "하나")];
    await goLive();
    const list = section().querySelector<HTMLElement>(".comment-list")!;
    // jsdom 은 배치를 계산하지 않아 크기를 정해 준다
    Object.defineProperty(list, "scrollHeight", { value: 500 });
    Object.defineProperty(list, "clientHeight", { value: 200 });

    list.scrollTop = 300; // 맨 아래
    comments = [comment(1, "하나"), comment(2, "둘")];
    await vi.advanceTimersByTimeAsync(5000);
    expect(list.scrollTop).toBe(500);

    list.scrollTop = 50; // 올려 읽는 중
    list.dispatchEvent(new Event("scroll"));
    comments = [comment(1, "하나"), comment(2, "둘"), comment(3, "셋")];
    await vi.advanceTimersByTimeAsync(5000);
    expect(list.scrollTop).toBe(50);
  });

  it("화면을 돌려 목록이 낮아져도 맨 아래를 보던 중이면 계속 따라간다", async () => {
    comments = [comment(1, "하나")];
    await goLive();
    const list = section().querySelector<HTMLElement>(".comment-list")!;
    let height = 260;
    Object.defineProperty(list, "scrollHeight", { value: 500 });
    Object.defineProperty(list, "clientHeight", { get: () => height });
    list.scrollTop = 240; // 맨 아래
    list.dispatchEvent(new Event("scroll"));

    height = 125; // 사용자는 스크롤하지 않았다
    resized();
    expect(list.scrollTop).toBe(500);

    list.scrollTop = 240; // 크기 알림보다 새 이야기가 먼저 와도 따라간다
    comments = [comment(1, "하나"), comment(2, "둘")];
    await vi.advanceTimersByTimeAsync(5000);
    expect(list.scrollTop).toBe(500);
  });

  it("요청이 끝나지 않으면 끊고 다음 차례에 다시 읽는다", async () => {
    hang = true;
    await goLive();
    hang = false;
    comments = [comment(1, "안녕")];
    await vi.advanceTimersByTimeAsync(15_000); // 끊기까지 10초 + 다음 차례 5초
    expect(bodies()).toEqual(["안녕"]);
  });

  it("이어서 세 번 읽지 못하면 알리고, 다시 읽히면 안내를 되돌린다", async () => {
    const note = () => document.getElementById("live-comments-note")!.textContent;
    commentsStatus = 503;
    await goLive();
    await vi.advanceTimersByTimeAsync(5000);
    expect(note()).toBe("5초마다 새로 와요");
    await vi.advanceTimersByTimeAsync(5000);
    expect(note()).toContain("불러오지 못하고 있어요");
    commentsStatus = 200;
    await vi.advanceTimersByTimeAsync(5000);
    expect(note()).toBe("5초마다 새로 와요");
  });

  it("불을 끄면 더 읽지 않고, 받은 이야기는 남긴다", async () => {
    comments = [comment(1, "안녕")];
    await goLive();
    document.getElementById("end-button")!.click();
    await vi.advanceTimersByTimeAsync(0);
    const before = reads();
    await vi.advanceTimersByTimeAsync(20_000);
    expect(reads()).toBe(before);
    expect(bodies()).toEqual(["안녕"]);
    expect(document.getElementById("live-comments-note")!.hidden).toBe(true);
  });
});
