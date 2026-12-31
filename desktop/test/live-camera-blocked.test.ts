import { afterEach, describe, expect, it, vi } from "vitest";
import template from "../../src/main/resources/templates/live/new.html?raw"; // 서버의 불 피우기 화면을 글자로 읽는다

/**
 * 카메라·마이크를 쓸 수 없을 때 불 피우기 화면(live/new.html)의 안내를 본다(#184).
 * 앱 창에는 주소창이 없어 브라우저와 고치는 방법이 다르다. 어느 앱인지는 서버가 data-app 에 적는다(AppClientWebTest).
 */
describe("카메라를 쓸 수 없을 때", () => {
  afterEach(() => vi.unstubAllGlobals());

  /** 화면을 그리고 스크립트를 실행한 뒤 안내 문구를 돌려준다. app 은 서버가 적을 data-app(브라우저면 없음). */
  async function messageFor(app: string | null, mediaDevices: unknown, secure = true): Promise<string> {
    vi.stubGlobal("isSecureContext", secure);
    vi.stubGlobal("navigator", { mediaDevices });
    const page = new DOMParser().parseFromString(template, "text/html");
    const script = [...page.querySelectorAll("script")].map((s) => s.textContent ?? "").find((s) => s.includes("start-form"))!;
    page.querySelectorAll("script").forEach((s) => s.remove());
    document.body.innerHTML = page.body.innerHTML;
    if (app) document.querySelector<HTMLElement>(".go-live")!.dataset.app = app;
    new Function(script)();
    await new Promise((resolve) => setTimeout(resolve, 0)); // getUserMedia 의 거절이 처리될 때까지
    expect(document.querySelector<HTMLElement>("#message")!.hidden).toBe(false);
    expect(document.querySelector<HTMLButtonElement>("#start-button")!.disabled).toBe(true);
    return document.querySelector("#message")!.textContent!;
  }

  /** getUserMedia 가 주어진 이름의 오류로 실패하는 기기. */
  const failing = (name: string) => ({ getUserMedia: () => Promise.reject(new DOMException("", name)) });

  it("macOS 앱에서 거절하면 시스템 설정의 위치를 알려 준다", async () => {
    const text = await messageFor("MACOS", failing("NotAllowedError"));
    expect(text).toContain("시스템 설정 → 개인정보 보호 및 보안");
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
});
