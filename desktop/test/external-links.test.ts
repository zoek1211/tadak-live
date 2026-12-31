import { beforeEach, describe, expect, it, vi } from "vitest";
import source from "../src-tauri/src/external_links.js?raw"; // 실행하지 않고 글자로 읽는다(Vite raw)
import contract from "./external-links.json";

/**
 * 앱 초기화 스크립트(external_links.js) 테스트. 이 스크립트는 Rust 이동 규칙과 "tadak-external:" 형식으로 약속하므로,
 * 만들어 내는 주소를 external-links.json 표와 맞춘다(같은 표를 cargo test 가 Rust 쪽에서 읽는다).
 * 실제 이동 대신 가짜 window 를 넘겨 location.href 에 무엇을 넣는지 본다(jsdom 은 다른 스킴으로 이동하지 못한다).
 */
/** 테스트마다 새 문서: 스크립트가 문서에 붙인 클릭 처리기가 다음 테스트에 남지 않게. */
let doc: Document;

/** 스크립트를 가짜 window 와 새 문서로 실행한다. 지금 페이지 주소는 pageUrl. */
function install(pageUrl = "https://tadak.zoek.im/signup") {
  const events = new EventTarget(); // beforeunload 처리기를 다는 곳. 진짜 window 에 남기지 않는다
  const fakeWindow = {
    location: { href: pageUrl },
    open: undefined as unknown,
    addEventListener: events.addEventListener.bind(events),
    dispatchEvent: events.dispatchEvent.bind(events),
    setTimeout: setTimeout.bind(globalThis),
  } as unknown as Window & { location: { href: string } };
  new Function("window", "document", source)(fakeWindow, doc);
  return fakeWindow;
}

/** 링크를 만들어 누른다. 누른 결과 기본 동작(실제 이동)이 막혔는지 돌려준다. */
function click(href: string, target?: string): boolean {
  const link = doc.createElement("a");
  link.href = href;
  if (target) link.target = target;
  link.append(doc.createElement("span")); // 링크 안의 요소를 눌러도 잡히는지
  doc.body.append(link);
  const event = new MouseEvent("click", { bubbles: true, cancelable: true });
  link.firstElementChild!.dispatchEvent(event);
  return event.defaultPrevented;
}

describe("external_links.js", () => {
  beforeEach(() => {
    doc = document.implementation.createHTMLDocument();
  });

  it.each(contract.cases)("새 창 링크 $href 를 누르면 약속한 주소($wrapped)로 이동한다", ({ href, wrapped }) => {
    const w = install();
    expect(click(href, "_blank")).toBe(true);
    expect(w.location.href).toBe(wrapped);
  });

  it("window.open 도 같은 형식으로 바꾸고 새 창 객체는 돌려주지 않는다", () => {
    const w = install();
    expect(w.open("/terms")).toBeNull();
    expect(w.location.href).toBe(contract.cases[0].wrapped.replace("%3Fa%3D1", ""));
  });

  it("다른 출처 링크는 target 이 없어도 사용자가 누른 것이라 브라우저로 넘긴다", () => {
    const w = install();
    expect(click("https://example.com/a")).toBe(true);
    expect(w.location.href).toBe("tadak-external:https%3A%2F%2Fexample.com%2Fa");
  });

  it("연락 이메일(target 없는 mailto) 링크도 메일 앱으로 넘긴다(Rust 는 감싸지 않은 mailto 를 막는다)", () => {
    const w = install();
    expect(click("mailto:help@zoek.im")).toBe(true);
    expect(w.location.href).toBe("tadak-external:mailto%3Ahelp%40zoek.im");
  });

  it("브라우저로 넘기는 이동은 화면을 떠나는 것이 아니라, 방송 중이어도 떠날지 묻지 않는다", () => {
    vi.useFakeTimers();
    const w = install();
    const page = vi.fn((event: Event) => event.preventDefault()); // 불 피우기 화면이 방송 중에 다는 처리기
    w.addEventListener("beforeunload", page);
    const leave = () => w.dispatchEvent(new Event("beforeunload", { cancelable: true }));

    click("https://example.com/a");
    expect(leave()).toBe(true); // 막히지 않음 = 묻지 않음
    vi.advanceTimersByTime(1_000);
    expect(leave()).toBe(false); // 진짜로 떠날 때는 묻는다
    vi.useRealTimers();
  });

  it.each([
    ["같은 출처 링크", "https://tadak.zoek.im/live/3"],
    ["앱 목록으로(iOS)", "tauri://localhost/"],
    ["앱 목록으로(Android)", "http://tauri.localhost/"],
  ])("%s 는 그대로 웹뷰 안에서 이동한다", (_name, href) => {
    const w = install();
    expect(click(href)).toBe(false);
    expect(w.location.href).toBe("https://tadak.zoek.im/signup");
  });
});
