import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import template from "../../src/main/resources/templates/live/new.html?raw"; // 서버의 불 피우기 화면을 글자로 읽는다

/** 테스트용 카메라·마이크 트랙. readyState 를 바꿔 iOS 가 끝낸 것을 흉내 낸다. */
type FakeTrack = { kind: "video" | "audio"; readyState: "live" | "ended"; stop: ReturnType<typeof vi.fn> };

/** 트랙 하나를 만든다. */
const track = (kind: FakeTrack["kind"]): FakeTrack => ({ kind, readyState: "live", stop: vi.fn() });

/** 트랙을 더하고 뺄 수 있는 MediaStream 흉내. */
function streamOf(...tracks: FakeTrack[]) {
  return {
    getTracks: () => [...tracks],
    getVideoTracks: () => tracks.filter((t) => t.kind === "video"),
    addTrack: (t: FakeTrack) => void tracks.push(t),
    removeTrack: (t: FakeTrack) => void tracks.splice(tracks.indexOf(t), 1),
  };
}

const flush = () => new Promise((resolve) => setTimeout(resolve, 0));

/**
 * iPhone 앱의 방송 화면(live/new.html). iOS 는 beforeunload 로 묻지 않고 앱이 뒤로 가면 카메라를 멈추므로,
 * 링크로 떠날 때 묻기와 돌아왔을 때 되살리기를 페이지가 맡는다.
 */
describe("iPhone 앱에서 방송 중", () => {
  let getUserMedia: ReturnType<typeof vi.fn>;
  let confirm: ReturnType<typeof vi.fn>;
  // 화면 스크립트가 window·document 에 단 리스너를 테스트마다 떼어, 앞 테스트의 화면이 함께 답하지 않게 한다
  let page: AbortController;

  beforeEach(() => {
    page = new AbortController();
    for (const target of [window, document]) {
      const add = target.addEventListener.bind(target) as (type: string, f: EventListener, o?: object) => void;
      vi.spyOn(target, "addEventListener").mockImplementation(((type: string, f: EventListener, o?: boolean | object) =>
        add(type, f, { ...(typeof o === "object" ? o : { capture: !!o }), signal: page.signal })) as never);
    }
  });

  afterEach(() => {
    page.abort();
    vi.restoreAllMocks();
    vi.unstubAllGlobals();
  });

  /** 화면을 열고 방송을 시작한다. */
  async function goLive(app: string, ...tracks: FakeTrack[]): Promise<void> {
    getUserMedia = vi.fn().mockResolvedValueOnce(streamOf(...tracks));
    confirm = vi.fn(() => false);
    vi.stubGlobal("isSecureContext", true);
    vi.stubGlobal("navigator", { mediaDevices: { getUserMedia } });
    vi.stubGlobal("confirm", confirm);
    vi.stubGlobal("WebSocket", class { close() {} });
    vi.stubGlobal("ResizeObserver", class { observe() {} }); // jsdom 에는 없다. 시청자 댓글 칸이 쓴다
    vi.stubGlobal("fetch", vi.fn(async () => new Response(JSON.stringify({ id: 7 }))));
    const html = new DOMParser().parseFromString(template, "text/html");
    const script = [...html.querySelectorAll("script")].map((s) => s.textContent ?? "").find((s) => s.includes("start-form"))!;
    html.querySelectorAll("script").forEach((s) => s.remove());
    document.body.innerHTML = html.body.innerHTML + '<a id="leave" href="#elsewhere">앱 목록으로</a>';
    document.querySelector<HTMLElement>(".go-live")!.dataset.app = app;
    new Function(script)();
    await flush();
    const form = document.querySelector<HTMLFormElement>("#start-form")!;
    Object.defineProperty(form, "title", { value: form.querySelector('[name="title"]') }); // jsdom 은 title 속성을 준다
    form.dispatchEvent(new Event("submit", { cancelable: true }));
    await flush();
  }

  /** 링크를 누르고, 이동이 막혔는지 돌려준다. */
  function clickLeave(): boolean {
    const event = new MouseEvent("click", { bubbles: true, cancelable: true });
    document.querySelector("#leave")!.dispatchEvent(event);
    return event.defaultPrevented;
  }

  /** 다른 앱에 갔다가 돌아온다(jsdom 의 visibilityState 는 늘 visible). */
  async function comeBack(): Promise<void> {
    document.dispatchEvent(new Event("visibilitychange"));
    await flush();
  }

  it("링크를 누르면 묻고, 취소하면 떠나지 않는다", async () => {
    await goLive("IOS", track("video"), track("audio"));
    expect(clickLeave()).toBe(true);
    confirm.mockReturnValue(true);
    expect(clickLeave()).toBe(false);
    expect(confirm).toHaveBeenCalledTimes(2);
  });

  it("macOS 앱은 네이티브가 물으므로 페이지는 묻지 않는다", async () => {
    await goLive("MACOS", track("video"));
    expect(clickLeave()).toBe(false);
    expect(confirm).not.toHaveBeenCalled();
  });

  it("돌아왔을 때 끝난 트랙만 새로 얻어 바꾼다", async () => {
    const video = track("video");
    const audio = track("audio");
    await goLive("IOS", video, audio);
    video.readyState = "ended";
    getUserMedia.mockResolvedValueOnce(streamOf(track("video")));
    await comeBack();
    expect(getUserMedia).toHaveBeenLastCalledWith({ video: expect.anything(), audio: false });
    expect(video.stop).toHaveBeenCalled();
    expect(audio.stop).not.toHaveBeenCalled();
  });

  it("트랙이 살아 있으면 카메라를 다시 요청하지 않는다", async () => {
    await goLive("IOS", track("video"), track("audio"));
    await comeBack();
    expect(getUserMedia).toHaveBeenCalledTimes(1);
  });

  it("되살리지 못하면 다시 불을 피우라고 알린다", async () => {
    const video = track("video");
    await goLive("IOS", video);
    video.readyState = "ended";
    getUserMedia.mockRejectedValueOnce(new DOMException("", "NotReadableError"));
    await comeBack();
    expect(document.querySelector("#message")!.textContent).toContain("다시 켜지 못했어요");
  });
});
