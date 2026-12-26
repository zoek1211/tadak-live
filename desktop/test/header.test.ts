import { describe, expect, it, vi } from "vitest";
import { renderHeaderActions } from "../src/header";

function setup() {
  const root = document.createElement("div");
  const h = { openWeb: vi.fn() };
  renderHeaderActions(root, "https://tadak.example.test", h);
  const button = (text: string) => [...root.querySelectorAll("button")].find((b) => b.textContent === text)!;
  return { root, h, button };
}

describe("renderHeaderActions", () => {
  it("웹 머리글처럼 불 피우기·영상 올리기·로그인·회원가입을 이 순서로 둔다", () => {
    const { root } = setup();
    expect([...root.querySelectorAll("button")].map((b) => b.textContent)).toEqual(["불 피우기", "영상 올리기", "로그인", "회원가입"]);
  });

  it("웹 머리글처럼 버튼 모양은 불 피우기 하나, 영상 올리기는 글자 링크로 둔다", () => {
    const { button } = setup();
    expect(button("불 피우기").className).toBe("button");
    expect(button("영상 올리기").className).toBe("button button-ghost");
  });

  it("휴대폰 앱(송출 없음)에서는 불 피우기를 빼고 그린다", () => {
    const root = document.createElement("div");
    renderHeaderActions(root, "https://tadak.example.test", { openWeb: vi.fn() }, false);
    expect([...root.querySelectorAll("button")].map((b) => b.textContent)).toEqual(["영상 올리기", "로그인", "회원가입"]);
  });

  it("휴대폰 앱에서는 영상 올리기가 남은 할 일의 맨 앞이라 테두리 버튼으로 둔다", () => {
    const root = document.createElement("div");
    renderHeaderActions(root, "https://tadak.example.test", { openWeb: vi.fn() }, false);
    expect(root.querySelector("button")!.className).toBe("button button-secondary");
  });

  it("불 피우기·영상 올리기를 누르면 서버의 웹 화면을 연다(창 제목은 도착 화면 제목)", () => {
    const { h, button } = setup();
    button("불 피우기").click();
    button("영상 올리기").click();
    expect(h.openWeb).toHaveBeenNthCalledWith(1, "https://tadak.example.test/live/new", "불 피우기");
    expect(h.openWeb).toHaveBeenNthCalledWith(2, "https://tadak.example.test/broadcasts/new", "다시 보기 올리기");
  });

  it("로그인을 누르면 서버의 웹 로그인 화면을 연다", () => {
    const { h, button } = setup();
    button("로그인").click();
    expect(h.openWeb).toHaveBeenCalledWith("https://tadak.example.test/login", "로그인");
  });

  it("회원가입을 누르면 서버의 웹 회원가입 화면을 연다", () => {
    const { h, button } = setup();
    button("회원가입").click();
    expect(h.openWeb).toHaveBeenCalledWith("https://tadak.example.test/signup", "회원가입");
  });
});
