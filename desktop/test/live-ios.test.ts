import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import template from "../../src/main/resources/templates/live/new.html?raw"; // 서버의 불 피우기 화면을 글자로 읽는다

/** 테스트용 카메라·마이크 트랙. readyState 를 바꿔 iOS 가 끝낸 것을 흉내 낸다. */
type FakeTrack = { kind: "video" | "audio"; readyState: "live" | "ended"; stop: ReturnType<typeof vi.fn>; onended?: () => void };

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
  /** 화면이 만든 방송자 WebSocket. 테스트가 서버 메시지를 보낸다. */
  let socket: { onmessage: (e: { data: string }) => void; onclose: () => void };

  /** 시청자 연결 흉내. sender 의 replaceTrack 으로 어느 트랙이 갈렸는지 본다. */
  class FakePeer {
    static last: FakePeer;
    senders: { track: FakeTrack; replaceTrack: ReturnType<typeof vi.fn> }[] = [];
    signalingState = "stable";
    localDescription = { sdp: "offer" };
    constructor() { FakePeer.last = this; }
    addTrack(track: FakeTrack) { this.senders.push({ track, replaceTrack: vi.fn() }); }
    getSenders() { return this.senders; }
    async createOffer() { return {}; }
    async setLocalDescription() {}
    close() {}
  }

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

  /** 화면을 열고 카메라 미리보기까지 켠다. */
  async function openPreview(app: string, ...tracks: FakeTrack[]): Promise<void> {
    getUserMedia = vi.fn().mockResolvedValueOnce(streamOf(...tracks));
    confirm = vi.fn(() => false);
    vi.stubGlobal("isSecureContext", true);
    vi.stubGlobal("navigator", { mediaDevices: { getUserMedia } });
    vi.stubGlobal("confirm", confirm);
    vi.stubGlobal("WebSocket", class {
      static OPEN = 1;
      readyState = 1;
      onmessage = () => {};
      onclose = () => {};
      constructor() { socket = this; }
      send() {}
      close() {}
    });
    vi.stubGlobal("RTCPeerConnection", FakePeer);
    vi.stubGlobal("loadIceServers", async () => ({ iceServers: [], relayMissed: false, refreshAfterSeconds: null }));
    vi.stubGlobal("ResizeObserver", class { observe() {} }); // jsdom 에는 없다. 시청자 댓글 칸이 쓴다
    vi.stubGlobal("fetch", vi.fn(async () => new Response(JSON.stringify({ id: 7 }))));
    const html = new DOMParser().parseFromString(template, "text/html");
    const script = [...html.querySelectorAll("script")].map((s) => s.textContent ?? "").find((s) => s.includes("start-form"))!;
    html.querySelectorAll("script").forEach((s) => s.remove());
    document.body.innerHTML = html.body.innerHTML + '<a id="leave" href="#elsewhere">앱 목록으로</a>';
    document.querySelector<HTMLElement>(".go-live")!.dataset.app = app;
    new Function(script)();
    await flush();
  }

  /** 불 피우기를 누른다. */
  async function pressStart(): Promise<void> {
    const form = document.querySelector<HTMLFormElement>("#start-form")!;
    Object.defineProperty(form, "title", { value: form.querySelector('[name="title"]') }); // jsdom 은 title 속성을 준다
    form.dispatchEvent(new Event("submit", { cancelable: true }));
    await flush();
  }

  /** 화면을 열고 방송을 시작한다. */
  async function goLive(app: string, ...tracks: FakeTrack[]): Promise<void> {
    await openPreview(app, ...tracks);
    await pressStart();
  }

  /** 서버가 보낸 메시지를 처리한다. */
  async function receive(message: object): Promise<void> {
    socket.onmessage({ data: JSON.stringify(message) });
    await flush();
  }

  const message = () => document.querySelector<HTMLElement>("#message")!;
  const started = () => vi.mocked(fetch).mock.calls.some(([url]) => url === "/live");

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

  it.each(["video", "audio"] as const)("시청자 연결에서 끝난 %s 트랙만 새 트랙으로 바꾼다", async (kind) => {
    const tracks = { video: track("video"), audio: track("audio") };
    await goLive("IOS", tracks.video, tracks.audio);
    await receive({ type: "viewer-joined", viewerId: "v1" });
    tracks[kind].readyState = "ended";
    const fresh = track(kind);
    getUserMedia.mockResolvedValueOnce(streamOf(fresh));
    await comeBack();
    for (const sender of FakePeer.last.senders) {
      if (sender.track.kind === kind) expect(sender.replaceTrack).toHaveBeenCalledWith(fresh);
      else expect(sender.replaceTrack).not.toHaveBeenCalled();
    }
  });

  it("화면이 보이는 채로 카메라가 끝나도 되살린다", async () => {
    const video = track("video");
    await goLive("IOS", video);
    video.readyState = "ended";
    getUserMedia.mockResolvedValueOnce(streamOf(track("video")));
    video.onended!();
    await flush();
    expect(getUserMedia).toHaveBeenCalledTimes(2);
  });

  it("방송 전 미리보기에서도 되살리고, 끝난 트랙으로는 방송을 시작하지 않는다", async () => {
    const video = track("video");
    await openPreview("IOS", video);
    video.readyState = "ended";
    getUserMedia.mockResolvedValueOnce(streamOf(track("video")));
    await pressStart(); // 이번에는 카메라만 다시 켠다
    expect(started()).toBe(false);
    expect(message().hidden).toBe(true); // 다 켜지면 "다시 켜고 있어요"가 사라진다
    await pressStart();
    expect(started()).toBe(true);
  });

  it("서버에 다시 연결돼도 카메라 실패 안내는 남는다", async () => {
    const video = track("video");
    await goLive("IOS", video);
    video.readyState = "ended";
    getUserMedia.mockRejectedValueOnce(new DOMException("", "NotReadableError"));
    await comeBack();
    await receive({ type: "authenticated" });
    expect(message().hidden).toBe(false);
    expect(message().textContent).toContain("다시 켜지 못했어요");
  });

  it("카메라를 얻는 중에 다시 돌아와도 한 번만 요청한다", async () => {
    const video = track("video");
    await goLive("IOS", video);
    video.readyState = "ended";
    getUserMedia.mockReturnValueOnce(new Promise(() => {})); // 아직 답이 없다
    await comeBack();
    await comeBack();
    expect(getUserMedia).toHaveBeenCalledTimes(2); // 미리보기 한 번, 되살리기 한 번
  });

  /** 답을 붙잡아 두는 getUserMedia. 얻는 동안 다른 일이 생기는 순서를 만든다. */
  function holdNextRequest() {
    let resolve!: (s: unknown) => void;
    let reject!: (e: unknown) => void;
    getUserMedia.mockReturnValueOnce(new Promise((ok, no) => { resolve = ok; reject = no; }));
    return { resolve, reject };
  }

  it("영상을 되살리는 동안 끝난 소리도 이어서 되살린다", async () => {
    const [video, audio] = [track("video"), track("audio")];
    await goLive("IOS", video, audio);
    await receive({ type: "viewer-joined", viewerId: "v1" });
    video.readyState = "ended";
    const request = holdNextRequest();
    video.onended!();
    audio.readyState = "ended";
    audio.onended!(); // 얻는 중이라 이 이벤트는 지나간다
    const fresh = track("audio");
    getUserMedia.mockResolvedValueOnce(streamOf(fresh));
    request.resolve(streamOf(track("video")));
    await flush();
    expect(getUserMedia).toHaveBeenLastCalledWith({ video: false, audio: true });
    expect(FakePeer.last.senders.find((s) => s.track.kind === "audio")!.replaceTrack).toHaveBeenCalledWith(fresh);
  });

  it("카메라를 바꾸는 동안 끝난 소리도 되살린다", async () => {
    const [video, audio] = [track("video"), track("audio")];
    await goLive("IOS", video, audio);
    const request = holdNextRequest();
    [...document.querySelectorAll("button")].find((b) => b.id.includes("switch"))!.click();
    audio.readyState = "ended";
    audio.onended!();
    getUserMedia.mockResolvedValueOnce(streamOf(track("audio")));
    request.resolve(streamOf(track("video")));
    await flush();
    expect(getUserMedia).toHaveBeenLastCalledWith({ video: false, audio: true });
  });

  it("되살리지 못했을 때는 스스로 다시 요청하지 않는다", async () => {
    const [video, audio] = [track("video"), track("audio")];
    await goLive("IOS", video, audio);
    video.readyState = "ended";
    const request = holdNextRequest();
    video.onended!();
    audio.readyState = "ended";
    audio.onended!();
    request.reject(new DOMException("", "NotReadableError"));
    await flush();
    expect(getUserMedia).toHaveBeenCalledTimes(2); // 미리보기 한 번, 실패한 되살리기 한 번
    expect(message().textContent).toContain("다시 켜지 못했어요");
  });
});
