import { beforeEach, expect, it } from "vitest";
import template from "../../src/main/resources/templates/broadcasts/detail.html?raw"; // 서버의 다시 보기 화면을 글자로 읽는다

/** 다시 보기 웹 화면이 재생 실패를 알리는지 본다. 휴대폰 앱은 앱 플레이어 없이 이 화면만 쓴다(SPEC-mobile-app.md 결정 8). */
let script: string;

beforeEach(() => {
  const page = new DOMParser().parseFromString(template, "text/html");
  script = [...page.querySelectorAll("script")].map((s) => s.textContent!).find((s) => s.includes("replay-error"))!;
  page.querySelectorAll("script").forEach((s) => s.remove());
  document.body.innerHTML = page.body.innerHTML;
});

const message = () => document.querySelector<HTMLElement>("#replay-error")!;

it("재생하지 못하면 안내를 보이고, 그 전에는 숨긴다", () => {
  new Function(script)();
  expect(message().hidden).toBe(true);

  document.querySelector("video")!.dispatchEvent(new Event("error"));

  expect(message().hidden).toBe(false);
  expect(message().textContent).toContain("영상을 재생하지 못했어요");
});

it("스크립트가 돌기 전에 이미 실패했어도 안내를 보인다", () => {
  Object.defineProperty(document.querySelector("video")!, "error", { value: {} }); // jsdom 의 video 에는 error 가 없다
  new Function(script)();
  expect(message().hidden).toBe(false);
});
