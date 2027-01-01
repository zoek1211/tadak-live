import { describe, expect, it, vi } from "vitest";
import { parseBroadcastList } from "../src/api";
import type { LoginCheck } from "../src/login-state";
import { renderPlayer } from "../src/player";
import { sampleResponse } from "./fixtures";

/** 모두 가짜인 처리기. 기본은 남의 영상이다. */
const handlers = (mine = false) => ({
  onBack: vi.fn(),
  onOpenWeb: vi.fn(),
  onOpenInBrowser: vi.fn(),
  isMine: vi.fn(async (): Promise<LoginCheck> => mine),
  onDelete: vi.fn(async () => {}),
});

const item = (i: number) => parseBroadcastList(sampleResponse).recorded[i];

describe("renderPlayer", () => {
  it("제목·방송한 사람·등록 시각과 영상(재생 주소, 조작 막대)을 그린다", () => {
    const root = document.createElement("div");
    renderPlayer(root, item(0), handlers());
    expect(root.querySelector("h1")!.textContent).toBe("첫 녹화");
    // 방송자와 시각은 점으로 잇지 않고 칸(span, time)을 나눈다
    const meta = root.querySelector(".card-meta")!;
    expect(meta.querySelector("span")!.textContent).toBe("타닥이");
    expect(meta.querySelector("time")!.textContent).toBe("2026-11-22 10:03");
    const video = root.querySelector("video")!;
    expect(video.getAttribute("src")).toBe("https://tadak.example.test/videos/a.mp4");
    expect(video.controls).toBe(true);
  });

  it("외부 영상도 등록된 주소로 같은 플레이어에서 재생한다", () => {
    const root = document.createElement("div");
    renderPlayer(root, item(1), handlers());
    expect(root.querySelector("video")!.getAttribute("src")).toBe("https://cdn.example.com/b.mp4");
  });

  it("목록으로·웹에서 열기 버튼이 처리기를 부른다", () => {
    const root = document.createElement("div");
    const h = handlers();
    renderPlayer(root, item(0), h);
    const button = (text: string) => [...root.querySelectorAll("button")].find((b) => b.textContent === text)!;
    button("목록으로").click();
    button("댓글·장작 넣기는 웹에서").click();
    button("브라우저로 열기").click();
    expect(h.onBack).toHaveBeenCalled();
    expect(h.onOpenWeb).toHaveBeenCalledWith(expect.objectContaining({ id: 2 }));
    expect(h.onOpenInBrowser).toHaveBeenCalledWith(expect.objectContaining({ id: 2 }));
  });

  it("휴대폰 앱에서는 없는 후원 대신 수정·삭제를 버튼에 적는다", () => {
    const root = document.createElement("div");
    const h = handlers();
    renderPlayer(root, item(0), h, true);
    expect(root.textContent).not.toContain("장작");
    [...root.querySelectorAll("button")].find((b) => b.textContent === "댓글·수정·삭제")!.click();
    expect(h.onOpenWeb).toHaveBeenCalled();
  });

  it("영상을 재생하지 못하면 안내를 보인다", () => {
    const root = document.createElement("div");
    renderPlayer(root, item(0), handlers());
    root.querySelector("video")!.dispatchEvent(new Event("error"));
    expect(root.textContent).toContain("영상을 재생하지 못했어요");
  });
});

describe("내 영상 삭제(#202)", () => {
  const find = (root: HTMLElement, text: string) => [...root.querySelectorAll("button")].find((b) => b.textContent === text);

  it("남의 영상이면 삭제가 없다", async () => {
    const root = document.createElement("div");
    const h = handlers(false);
    renderPlayer(root, item(0), h);
    await h.isMine.mock.results[0].value;
    await Promise.resolve();
    expect(find(root, "삭제")).toBeUndefined();
  });

  it("다시 확인하면 재생 중인 영상은 두고 삭제만 붙이거나 뗀다", async () => {
    const root = document.createElement("div");
    const h = handlers(false);
    const view = renderPlayer(root, item(0), h);
    const video = root.querySelector("video");

    h.isMine.mockResolvedValue(true);
    await view.refreshOwnership();
    await view.refreshOwnership();
    expect([...root.querySelectorAll("button")].filter((b) => b.textContent === "삭제")).toHaveLength(1);

    h.isMine.mockResolvedValue("unknown"); // 잠깐 끊김: 있던 버튼을 떼지 않는다
    await view.refreshOwnership();
    expect(find(root, "삭제")).toBeDefined();

    h.isMine.mockResolvedValue(false);
    await view.refreshOwnership();
    expect(find(root, "삭제")).toBeUndefined();
    expect(root.querySelector("video")).toBe(video);
  });

  it("늦게 온 옛 답이 새 답을 덮지 않는다", async () => {
    const root = document.createElement("div");
    const h = handlers();
    let answerOld!: (mine: LoginCheck) => void;
    h.isMine.mockReturnValueOnce(new Promise((resolve) => (answerOld = resolve)));
    const view = renderPlayer(root, item(0), h);

    h.isMine.mockResolvedValue(true); // 그사이 로그인함
    await view.refreshOwnership();
    answerOld(false);
    await new Promise((resolve) => setTimeout(resolve));
    expect(find(root, "삭제")).toBeDefined();
  });

  it("먼저 묻고, 취소하면 지우지 않는다", async () => {
    const root = document.createElement("div");
    const h = handlers(true);
    renderPlayer(root, item(0), h);
    await vi.waitFor(() => expect(find(root, "삭제")).toBeDefined());

    find(root, "삭제")!.click();
    expect(root.textContent).toContain("되돌릴 수 없어요");
    find(root, "취소")!.click();

    expect(h.onDelete).not.toHaveBeenCalled();
    expect(find(root, "삭제")).toBeDefined();
    expect(root.textContent).not.toContain("되돌릴 수 없어요");
  });

  it("지우지 못하면 알리고 다시 누를 수 있다", async () => {
    const root = document.createElement("div");
    const h = handlers(true);
    h.onDelete.mockRejectedValueOnce(new Error("offline"));
    renderPlayer(root, item(0), h);
    await vi.waitFor(() => expect(find(root, "삭제")).toBeDefined());

    find(root, "삭제")!.click();
    const confirm = find(root, "지우기")!;
    confirm.click();
    expect(confirm.disabled).toBe(true); // 기다리는 동안 두 번 보내지 않는다

    await vi.waitFor(() => expect(root.querySelector("[role=alert]")!.textContent).toContain("확인하지 못했어요"));
    expect(confirm.disabled).toBe(false);
    confirm.click();
    expect(h.onDelete).toHaveBeenCalledTimes(2);
  });
});
