import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import layout from "../../src/main/resources/templates/fragments/layout.html?raw"; // 서버의 공통 머리 조각을 글자로 읽는다

/**
 * 로그아웃 뒤 뒤로 가기로 되살아난 회원 화면을 가리는 조각(#187, layout.html 의 member-page-guard).
 * jsdom 에는 화면을 되살리는 기능이 없어 pagehide·pageshow 를 직접 보낸다. 실제 브라우저가 화면을 되살리는지는 여기서 보지 않는다.
 */
const source = new DOMParser().parseFromString(layout, "text/html").getElementById("member-page-guard")!.textContent!;

describe("되살아난 회원 화면", () => {
  const root = document.documentElement;
  const page = window as Window & { tadakOnAir?: () => boolean };
  const go = { reload: vi.fn(), replace: vi.fn() };
  let added: Array<[string, EventListener]> = [];

  /** 토큰 "mine" 으로 그린 화면에서 조각을 실행한다. leaveTo 는 POST 결과 화면에만 있다. */
  function openPage(leaveTo: string | null = null) {
    document.head.innerHTML = '<meta name="_csrf" content="mine">';
    const add = window.addEventListener.bind(window);
    vi.spyOn(window, "addEventListener").mockImplementation((type: string, listener: unknown) => {
      added.push([type, listener as EventListener]);
      add(type, listener as EventListener);
    });
    // jsdom 의 location 은 바꿔 끼울 수 없어, 조각이 쓰는 두 전역을 인자로 넘긴다
    const doc = { documentElement: root, currentScript: { getAttribute: () => leaveTo }, querySelector: document.querySelector.bind(document),
      get cookie() { return document.cookie; } };
    new Function("document", "location", source)(doc, go);
  }
  const leave = () => window.dispatchEvent(new Event("pagehide"));
  const show = (persisted: boolean) => window.dispatchEvent(Object.assign(new Event("pageshow"), { persisted }));
  const state = () => root.getAttribute("data-member-page");

  beforeEach(() => {
    document.cookie = "XSRF-TOKEN=mine";
  });
  afterEach(() => {
    added.forEach(([type, listener]) => window.removeEventListener(type, listener));
    added = [];
    delete page.tadakOnAir;
    root.removeAttribute("data-member-page");
    vi.restoreAllMocks();
    go.reload.mockReset();
    go.replace.mockReset();
  });

  it("떠날 때 미리 가린다", () => {
    openPage();
    expect(state()).toBeNull();
    leave();
    expect(state()).toBe("away");
  });

  it("로그인이 그대로면 새로 고치지 않고 다시 보인다", () => {
    openPage();
    leave();
    show(true);
    expect(state()).toBeNull();
    expect(go.reload).not.toHaveBeenCalled();
  });

  it.each([["로그아웃(쿠키 없음)", "XSRF-TOKEN=; max-age=0"], ["다른 회원", "XSRF-TOKEN=other"], ["앞부분만 같은 토큰", "XSRF-TOKEN=mine2"]])(
    "로그인이 바뀌었으면 가린 채 새로 고친다: %s", (_, cookie) => {
      openPage();
      leave();
      document.cookie = cookie;
      show(true);
      expect(state()).toBe("away");
      expect(go.reload).toHaveBeenCalledOnce();
    });

  it("POST 결과 화면은 다시 보내지 않고 정해 둔 곳으로 간다", () => {
    openPage("/broadcasts");
    leave();
    document.cookie = "XSRF-TOKEN=other";
    show(true);
    expect(go.replace).toHaveBeenCalledWith("/broadcasts");
    expect(go.reload).not.toHaveBeenCalled();
  });

  it("방송 중인 화면은 새로 고치지 않고 머리글만 가린다", () => {
    openPage();
    page.tadakOnAir = () => true;
    leave();
    document.cookie = "XSRF-TOKEN=other";
    show(true);
    expect(state()).toBe("stale");
    expect(go.reload).not.toHaveBeenCalled();
  });

  it("서버에서 막 받은 화면은 토큰이 달라도 새로 고치지 않는다(되풀이 방지)", () => {
    openPage();
    document.cookie = "XSRF-TOKEN=other";
    show(false);
    expect(state()).toBeNull();
    expect(go.reload).not.toHaveBeenCalled();
  });
});
