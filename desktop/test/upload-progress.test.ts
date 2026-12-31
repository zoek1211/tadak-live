import { afterEach, describe, expect, it, vi } from "vitest";
import template from "../../src/main/resources/templates/broadcasts/new.html?raw"; // 서버의 다시 보기 올리기 화면을 글자로 읽는다

/** 보내지 않고 테스트가 직접 결과를 내는 XMLHttpRequest. */
class FakeXhr {
  static last: FakeXhr;
  static count = 0;
  upload: { onprogress?: (e: object) => void } = {};
  onload = () => {};
  onerror = () => {};
  status = 0;
  responseText = "";
  responseURL = "";
  constructor() { FakeXhr.last = this; FakeXhr.count += 1; }
  open() {}
  send() {}
}

/** 큰 영상을 올리는 동안 화면이 멈춘 것처럼 보이지 않는지 본다. */
describe("다시 보기 올리기의 진행 표시", () => {
  const assign = vi.fn();
  const $ = <T extends HTMLElement>(id: string) => document.getElementById(id) as T;

  afterEach(() => { vi.unstubAllGlobals(); assign.mockReset(); });

  /** 화면을 그리고 올리기를 누른다. 브라우저의 원래 폼 전송이 막혔는지 돌려준다. */
  function submit(withFile = true): boolean {
    FakeXhr.count = 0;
    vi.stubGlobal("XMLHttpRequest", FakeXhr);
    vi.stubGlobal("location", { assign });
    const page = new DOMParser().parseFromString(template, "text/html");
    const script = page.querySelector("main ~ script, main + script")!.textContent!;
    page.querySelectorAll("script").forEach((s) => s.remove());
    document.body.innerHTML = page.body.innerHTML;
    $("upload-error").scrollIntoView = $("upload-status").scrollIntoView = vi.fn(); // jsdom 에 없다
    const files = withFile ? [new File(["x"], "a.mov")] : [];
    Object.defineProperty(document.querySelector('[name="videoFile"]')!, "files", { value: files });
    new Function(script)();
    return press();
  }

  /** 폼을 보낸다. */
  function press(): boolean {
    const event = new Event("submit", { cancelable: true });
    $("upload-form").dispatchEvent(event);
    return event.defaultPrevented;
  }

  it("몇 % 올렸는지 보이고, 끝나면 서버가 돌려준 화면으로 간다", () => {
    expect(submit()).toBe(true);
    FakeXhr.last.upload.onprogress!({ lengthComputable: true, loaded: 40, total: 100 });
    expect($("upload-text").textContent).toContain("40%");
    FakeXhr.last.upload.onprogress!({ lengthComputable: true, loaded: 100, total: 100 });
    expect($("upload-text").textContent).toContain("저장하는 중");
    Object.assign(FakeXhr.last, { status: 200, responseURL: "https://tadak.example.test/broadcasts/9" }).onload();
    expect(assign).toHaveBeenCalledWith("https://tadak.example.test/broadcasts/9");
  });

  it("올리는 중에 다시 눌러도 한 번만 보낸다", () => {
    submit();
    expect(press()).toBe(true);
    expect(FakeXhr.count).toBe(1);
  });

  it("거절되면 서버가 적은 이유를 보이고 다시 올릴 수 있다", () => {
    submit();
    Object.assign(FakeXhr.last, { status: 400, responseText: '<p id="upload-error">제목을 입력해 주세요.</p>' }).onload();
    expect($("upload-error").textContent).toBe("제목을 입력해 주세요.");
    expect($("upload-error").hidden).toBe(false);
    expect($<HTMLButtonElement>("upload-button").disabled).toBe(false);
  });

  it("연결이 끊기면 다시 하라고 알린다", () => {
    submit();
    FakeXhr.last.onerror();
    expect($("upload-error").textContent).toContain("올리지 못했어요");
  });

  it("영상 주소만 적었으면 평소처럼 폼을 보낸다", () => {
    expect(submit(false)).toBe(false);
    expect(FakeXhr.count).toBe(0);
  });
});
