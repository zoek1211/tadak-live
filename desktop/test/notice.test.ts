import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { showNotice } from "../src/notice";

describe("showNotice", () => {
  beforeEach(() => {
    document.body.innerHTML = "";
    vi.useFakeTimers();
  });

  afterEach(() => {
    vi.useRealTimers();
  });

  const notices = () => document.querySelectorAll("[data-app-notice]");

  it("화면 위에 안내 문구를 보여 주고, 화면 읽기 프로그램이 읽도록 알린다", () => {
    showNotice("서버에 연결하지 못했습니다.");
    const node = notices()[0] as HTMLElement;
    expect(node.textContent).toBe("서버에 연결하지 못했습니다.");
    expect(node.getAttribute("role")).toBe("status");
    expect(node.hidden).toBe(false);
  });

  it("여러 번 불러도 안내는 하나만 두고 문구를 바꾼다", () => {
    showNotice("첫 안내");
    showNotice("둘째 안내");
    expect(notices()).toHaveLength(1);
    expect(notices()[0].textContent).toBe("둘째 안내");
  });

  it("잠시 뒤 저절로 숨는다", () => {
    showNotice("안내");
    vi.advanceTimersByTime(5000);
    expect((notices()[0] as HTMLElement).hidden).toBe(true);
  });

  it("문구는 글자로만 넣는다(HTML 로 해석하지 않음)", () => {
    showNotice("<img src=x onerror=alert(1)>");
    expect(notices()[0].querySelector("img")).toBeNull();
  });
});
