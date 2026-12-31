import { afterEach, describe, expect, it, vi } from "vitest";
import template from "../../src/main/resources/templates/live/new.html?raw"; // 서버의 불 피우기 화면을 글자로 읽는다

/**
 * 카메라·마이크를 쓸 수 없을 때 불 피우기 화면(live/new.html)의 안내를 본다(#184).
 * 앱 창에는 주소창이 없어 브라우저와 고치는 방법이 다르다. 어느 앱인지는 서버가 data-app 에 적는다(AppClientWebTest).
 */
describe("카메라를 쓸 수 없을 때", () => {
  /** 화면이 만든 WebSocket. 테스트가 onclose 를 불러 연결이 끊긴 것을 흉내 낸다. */
  type FakeSocket = { onclose: (() => void) | null };

  afterEach(() => {
    vi.useRealTimers();
    vi.unstubAllGlobals();
  });

  /** 카메라를 쓸 수 없는 화면을 열고 안내 문구를 돌려준다. */
  async function messageFor(app: string | null, mediaDevices: unknown, secure = true): Promise<string> {
    await openPage(app, mediaDevices, secure);
    expect(document.querySelector<HTMLElement>("#message")!.hidden).toBe(false);
    expect(document.querySelector<HTMLButtonElement>("#start-button")!.disabled).toBe(true);
    return document.querySelector("#message")!.textContent!;
  }

  /** 화면을 그리고 스크립트를 실행한다. app 은 서버가 적을 data-app(브라우저면 없음). */
  async function openPage(app: string | null, mediaDevices: unknown, secure = true): Promise<void> {
    vi.stubGlobal("isSecureContext", secure);
    vi.stubGlobal("scrollTo", () => {}); // jsdom 에는 없다
    vi.stubGlobal("ResizeObserver", class { observe() {} }); // jsdom 에는 없다
    vi.stubGlobal("navigator", { mediaDevices });
    const page = new DOMParser().parseFromString(template, "text/html");
    const script = [...page.querySelectorAll("script")].map((s) => s.textContent ?? "").find((s) => s.includes("start-form"))!;
    page.querySelectorAll("script").forEach((s) => s.remove());
    document.body.innerHTML = page.body.innerHTML;
    if (app) document.querySelector<HTMLElement>(".go-live")!.dataset.app = app;
    new Function(script)();
    await flush(); // getUserMedia 의 결과가 처리될 때까지
  }

  const flush = () => new Promise((resolve) => setTimeout(resolve, 0));

  /** 카메라가 켜진 화면에서 방송을 시작한다. 처음 한 번만 카메라를 주고, 그 뒤의 요청(전환)은 실패한다. */
  async function goLive(app: string | null): Promise<FakeSocket[]> {
    const sockets: FakeSocket[] = [];
    vi.stubGlobal("WebSocket", class implements FakeSocket {
      onclose: (() => void) | null = null;
      constructor() { sockets.push(this); }
      close() {}
    });
    vi.stubGlobal("fetch", vi.fn(async () => new Response(JSON.stringify({ id: 7, onAir: true }))));
    const stream = { getTracks: () => [], getVideoTracks: () => [], addTrack() {}, removeTrack() {} };
    const getUserMedia = vi.fn().mockRejectedValue(new DOMException("", "NotReadableError")).mockResolvedValueOnce(stream);
    await openPage(app, { getUserMedia });
    const form = document.querySelector<HTMLFormElement>("#start-form")!;
    // 브라우저는 form.title 로 name="title" 입력 칸을 주지만 jsdom 은 title 속성(빈 글자)을 준다
    Object.defineProperty(form, "title", { value: form.querySelector('[name="title"]') });
    form.dispatchEvent(new Event("submit", { cancelable: true }));
    await flush();
    return sockets;
  }

  const message = () => document.querySelector<HTMLElement>("#message")!;

  /** 카메라 전환 버튼을 누른다. works 면 이번 요청에 카메라를 주고, 아니면 계속 실패한다. */
  async function pressSwitch(works: boolean): Promise<void> {
    if (works) {
      const track = { kind: "video", stop() {} };
      const stream = { getTracks: () => [track], getVideoTracks: () => [track] };
      (navigator.mediaDevices.getUserMedia as ReturnType<typeof vi.fn>).mockResolvedValueOnce(stream);
    }
    document.querySelector<HTMLButtonElement>("#switch-camera-button")!.click();
    await flush();
  }

  /** 방송 중 카메라 전환과 이전 카메라로 되돌리기가 모두 실패했을 때의 안내. */
  async function switchFailure(app: string | null): Promise<string> {
    await goLive(app);
    await pressSwitch(false);
    return document.querySelector("#message")!.textContent!;
  }

  /** 서버와 끊긴 뒤 20번 다시 접속해도 안 됐을 때의 안내. */
  async function reconnectGivenUp(app: string | null): Promise<string> {
    const sockets = await goLive(app);
    vi.useFakeTimers(); // 재시도 간격(최대 5초)을 기다리지 않는다
    for (let i = 0; i < 21; i++) {
      sockets.at(-1)!.onclose!();
      await vi.advanceTimersByTimeAsync(5000);
    }
    expect(sockets).toHaveLength(21); // 처음 접속과 재시도 20번. 그 뒤로는 멈춘다
    return document.querySelector("#message")!.textContent!;
  }

  /** getUserMedia 가 주어진 이름의 오류로 실패하는 기기. */
  const failing = (name: string) => ({ getUserMedia: () => Promise.reject(new DOMException("", name)) });

  it("macOS 앱에서 거절하면 시스템 설정의 위치를 알려 준다", async () => {
    const text = await messageFor("MACOS", failing("NotAllowedError"));
    expect(text).toContain("시스템 설정 → 개인정보 보호 및 보안");
    expect(text).toContain("시스템 환경설정 → 보안 및 개인 정보 보호"); // macOS 12 이하의 이름(minimumSystemVersion 은 11.0)
    expect(text).toContain("Tadak Live"); // 시스템 설정 목록에 보이는 이름(tauri.conf.json productName)
    expect(text).not.toContain("주소창");
  });

  it("브라우저에서 거절하면 주소창의 사이트 설정을 알려 준다", async () => {
    expect(await messageFor(null, failing("NotAllowedError"))).toContain("주소창 옆 자물쇠");
  });

  it("Windows 앱에서 거절하면 없는 주소창 대신 브라우저로 열기를 알려 준다", async () => {
    const text = await messageFor("WINDOWS", failing("NotAllowedError"));
    expect(text).toContain("브라우저로 열기");
    expect(text).not.toContain("주소창");
  });

  it("iPhone 앱에서 거절하면 iPhone 설정의 위치를 알려 준다", async () => {
    const text = await messageFor("IOS", failing("NotAllowedError"));
    expect(text).toContain("설정 → 앱 → Tadak Live");
    expect(text).not.toContain("주소창");
  });

  it("카메라를 선언하지 않은 옛 iPhone 앱에는 새 버전과 다른 브라우저를 안내한다", async () => {
    const text = await messageFor("IOS", undefined);
    expect(text).toContain("새 버전");
    expect(text).toContain("Safari나 Chrome");
  });

  it("macOS 앱에 카메라 기능이 없으면 새 버전과 브라우저를 안내한다", async () => {
    const text = await messageFor("MACOS", undefined);
    expect(text).toContain("새 버전");
    expect(text).toContain("브라우저로 열기");
    expect(text).not.toContain("HTTPS"); // 주소는 문제가 아니다
  });

  it("앱 표시가 없는 옛 앱이나 옛 브라우저에는 다른 브라우저를 안내한다", async () => {
    const text = await messageFor(null, undefined);
    expect(text).toContain("Safari나 Chrome");
    expect(text).not.toContain("브라우저로 열기"); // 막대가 없는 화면이다
  });

  it("안전하지 않은 주소면 HTTPS 를 안내한다", async () => {
    expect(await messageFor(null, undefined, false)).toContain("HTTPS");
  });

  it("앱에는 새로고침 버튼이 없으므로 화면을 다시 열라고 한다", async () => {
    expect(await messageFor("MACOS", failing("NotFoundError"))).toContain("이 화면을 다시 열어");
    expect(await messageFor(null, failing("NotFoundError"))).toContain("새로고침");
  });

  it("방송 중 카메라 전환이 실패하면 앱에서는 방송을 끊지 않는 방법부터 알려 준다", async () => {
    const text = await switchFailure("MACOS");
    expect(text).toContain("카메라 전환 버튼을 다시 눌러");
    expect(text).not.toContain("새로고침");
    expect(await switchFailure(null)).toContain("새로고침한 뒤 방송을 다시 시작해");
  });

  it("다시 눌러 카메라가 켜지면 실패 안내를 지운다", async () => {
    await switchFailure("MACOS");
    expect(message().hidden).toBe(false);
    await pressSwitch(true);
    expect(message().hidden).toBe(true); // 남아 있으면 멀쩡한 방송을 끄게 된다
  });

  it("카메라를 바꿔도 서버 연결 안내는 지우지 않는다", async () => {
    const sockets = await goLive("MACOS");
    await pressSwitch(false); // 카메라 안내가 먼저 나왔다가 연결 안내로 바뀐 경우
    sockets.at(-1)!.onclose!();
    await pressSwitch(true);
    expect(message().hidden).toBe(false);
    expect(message().textContent).toContain("다시 연결하고 있어요");
  });

  it("이전 카메라로 되돌렸으면 바뀌지 않은 이유를 남겨 두고, 다음 전환이 되면 지운다", async () => {
    await goLive("MACOS");
    const getUserMedia = navigator.mediaDevices.getUserMedia as ReturnType<typeof vi.fn>;
    getUserMedia.mockRejectedValueOnce(new DOMException("", "NotReadableError")); // 새 카메라는 실패하고
    await pressSwitch(true); // 이전 카메라는 켜진다
    expect(message().hidden).toBe(false);
    expect(message().textContent).toContain("이전 카메라로 되돌릴게요");
    await pressSwitch(true);
    expect(message().hidden).toBe(true);
  });

  it("다시 접속하기를 포기하면 앱에서는 떠나기 전에 방송이 보이는지 확인하게 한다", async () => {
    const text = await reconnectGivenUp("MACOS");
    expect(text).toContain("이 화면을 떠나면 방송이 꺼지니");
    expect(text).not.toContain("새로고침");
  });

  it("다시 접속하기를 포기하면 브라우저에서는 새로고침을 안내한다", async () => {
    expect(await reconnectGivenUp(null)).toContain("새로고침해 주세요");
  });
});
