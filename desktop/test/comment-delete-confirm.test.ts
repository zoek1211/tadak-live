import { afterEach, describe, expect, it, vi } from "vitest";
import template from "../../src/main/resources/templates/fragments/comments.html?raw"; // 서버의 댓글 조각을 글자로 읽는다

/** 댓글을 지우기 전에 묻고, 취소하면 보내지 않는지 본다. 서버가 그린 댓글과 5초마다 스크립트가 다시 그리는 댓글이 같아야 한다. */
describe("댓글 지우기 확인", () => {
  afterEach(() => {
    vi.useRealTimers();
    vi.unstubAllGlobals();
  });

  /** 지우기 폼을 보내 보고, 막혔는지 돌려준다. */
  function deleteBlocked(answer: boolean): boolean {
    const confirm = vi.fn(() => answer);
    vi.stubGlobal("confirm", confirm);
    const button = [...document.querySelectorAll("button")].find((b) => b.textContent === "지우기")!;
    const form = button.closest("form")!;
    // jsdom 은 onsubmit="…" 속성을 자기 window 에서 실행해 위의 가짜 confirm 을 보지 못한다. 속성이면 그 코드를 여기서 실행한다
    const inline = form.getAttribute("onsubmit");
    const sends = inline ? new Function(inline)() : form.onsubmit!(new Event("submit") as SubmitEvent);
    expect(confirm).toHaveBeenCalledOnce();
    return sends === false;
  }

  /** 조각을 화면에 넣고 스크립트 글자를 돌려준다. */
  function open(): string {
    const page = new DOMParser().parseFromString(template, "text/html");
    const script = [...page.querySelectorAll("script")].map((s) => s.textContent!).find((s) => s.includes("setInterval(poll"))!;
    page.querySelectorAll("script").forEach((s) => s.remove());
    document.body.innerHTML = page.body.innerHTML;
    return script;
  }

  it("서버가 그린 댓글", () => {
    open();
    expect(deleteBlocked(false)).toBe(true);
    expect(deleteBlocked(true)).toBe(false);
  });

  it("스크립트가 다시 그린 댓글", async () => {
    vi.useFakeTimers();
    vi.stubGlobal("ResizeObserver", class { observe() {} }); // jsdom 에는 없다
    const comment = { id: 3, mine: true, body: "안녕", authorNickname: "나", createdAt: "2026-12-31T00:00:00Z" };
    vi.stubGlobal("fetch", async () => new Response(JSON.stringify([comment])));
    new Function(open())();
    await vi.advanceTimersByTimeAsync(5000);
    expect(document.querySelector('[data-comment-id="3"]')).not.toBeNull();
    expect(deleteBlocked(false)).toBe(true);
    expect(deleteBlocked(true)).toBe(false);
  });
});
