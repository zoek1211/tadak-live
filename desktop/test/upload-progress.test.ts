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
  const GB = 1024 ** 3;
  const assign = vi.fn();
  const $ = <T extends HTMLElement>(id: string) => document.getElementById(id) as T;

  afterEach(() => { vi.unstubAllGlobals(); assign.mockReset(); });

  /** 화면을 그리고 올리기를 누른다. 브라우저의 원래 폼 전송이 막혔는지 돌려준다. size 는 파일 크기(바이트), limit 은 서버가 채우는 한도다. */
  function submit(withFile = true, { title = "눈 오는 날", url = "", size = 1, limit = 2 * GB } = {}): boolean {
    FakeXhr.count = 0;
    vi.stubGlobal("XMLHttpRequest", FakeXhr);
    vi.stubGlobal("location", { assign });
    const page = new DOMParser().parseFromString(template, "text/html");
    const script = page.querySelector("main ~ script, main + script")!.textContent!;
    page.querySelectorAll("script").forEach((s) => s.remove());
    document.body.innerHTML = page.body.innerHTML;
    $("upload-error").scrollIntoView = $("upload-status").scrollIntoView = vi.fn(); // jsdom 에 없다
    $("upload-form").dataset.maxBytes = String(limit);
    document.querySelector<HTMLInputElement>('[name="title"]')!.value = title;
    document.querySelector<HTMLInputElement>('[name="videoUrl"]')!.value = url;
    const files = withFile ? [{ size }] : [];
    Object.defineProperty(document.querySelector('[name="videoFile"]')!, "files", { value: files });
    // jsdom 의 FormData 는 가짜 파일을 받지 않는다. 보내는 내용은 여기서 보지 않는다
    vi.stubGlobal("FormData", class {});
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

  it.each([
    ["공백뿐인 제목", { title: "  " }, "제목을 입력해 주세요."],
    ["파일과 주소를 둘 다", { url: "https://example.com/a.mp4" }, "하나만 입력해 주세요"],
    ["한도를 넘는 파일", { size: 2 * GB + 1 }, "2GB까지"],
  ])("%s 넣으면 보내지 않고 바로 알린다", (_name, input, text) => {
    submit(true, input);
    expect(FakeXhr.count).toBe(0);
    expect($("upload-error").textContent).toContain(text);
  });

  it("서버 한도가 -1(제한 없음)이면 큰 파일도 보내고, 거절돼도 없는 한도를 말하지 않는다", () => {
    submit(true, { size: 5 * GB, limit: -1 });
    expect(FakeXhr.count).toBe(1);
    Object.assign(FakeXhr.last, { status: 413, responseText: "" }).onload();
    expect($("upload-error").textContent).toBe("영상이 너무 커요.");
  });

  it.each([
    [403, "새로 고친 뒤"],
    [413, "2GB까지"],
    [500, "서버에 문제"],
  ])("이유가 없는 오류 화면(%i)이면 상태에 맞게 알린다", (status, text) => {
    submit();
    Object.assign(FakeXhr.last, { status, responseText: "<h1>오류</h1>" }).onload();
    expect($("upload-error").textContent).toContain(text);
  });

  it("올린 뒤 뒤로 와서 화면이 되살아나면 다시 올릴 수 있다", () => {
    submit();
    window.dispatchEvent(Object.assign(new Event("pageshow"), { persisted: true }));
    expect($<HTMLButtonElement>("upload-button").disabled).toBe(false);
    expect($("upload-status").hidden).toBe(true);
  });

  it("화면 낭독기에는 1%마다가 아니라 단계가 바뀔 때만 알린다", () => {
    submit();
    const before = $("upload-stage").textContent;
    FakeXhr.last.upload.onprogress!({ lengthComputable: true, loaded: 40, total: 100 });
    expect($("upload-stage").textContent).toBe(before);
    FakeXhr.last.upload.onprogress!({ lengthComputable: true, loaded: 100, total: 100 });
    expect($("upload-stage").textContent).toContain("저장");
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
