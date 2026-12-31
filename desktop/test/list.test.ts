import { beforeEach, describe, expect, it, vi } from "vitest";
import { parseBroadcastList } from "../src/api";
import { onAirLives, renderList } from "../src/list";
import { sampleResponse } from "./fixtures";

const handlers = () => ({ onOpenLive: vi.fn(), onOpenLiveInBrowser: vi.fn(), onOpenRecorded: vi.fn(), onOpenWeb: vi.fn(), onRetry: vi.fn() });

describe("onAirLives", () => {
  it("방송 중인 라이브만 남긴다(종료는 앱에서 볼 게 없음)", () => {
    const lives = onAirLives(parseBroadcastList(sampleResponse));
    expect(lives.map((l) => l.id)).toEqual([3]);
  });
});

describe("renderList", () => {
  let root: HTMLElement;
  beforeEach(() => {
    root = document.createElement("div");
  });

  it("지금 타는 중과 다시 보기 두 줄을 그리고 라이브에 불가에 N명을 쓴다", () => {
    renderList(root, { kind: "ok", data: parseBroadcastList(sampleResponse) }, handlers());
    const headings = [...root.querySelectorAll("h2")].map((h) => h.textContent);
    expect(headings).toEqual(["지금 타는 중", "다시 보기"]);
    // 웹 홈처럼 첫 라이브는 큰 화면(배지·인원)으로, 제목과 방송자는 그 아래 장작 옆 글로 나뉜다
    const live = root.querySelectorAll("[data-live-id]");
    expect(live).toHaveLength(1);
    expect(live[0].getAttribute("aria-label")).toBe("저녁 산책 라이브 보러 가기");
    expect(live[0].textContent).toContain("불가에 2명");
    expect(root.querySelector(".campfire__title")?.textContent).toBe("저녁 산책 라이브");
    const recorded = [...root.querySelectorAll("[data-recorded-id]")];
    expect(recorded.map((el) => el.getAttribute("data-recorded-id"))).toEqual(["2", "1"]);
    expect(recorded[0].textContent).toContain("2026-11-22 10:03");
    expect(recorded[0].textContent).toContain("타닥이");
  });

  it("라이브가 있으면 장면을 한 화면에 담고, 앉은 사람 수만큼 불을 키운다(5명 이상은 가장 큰 불)", () => {
    const data = parseBroadcastList(sampleResponse);
    const seatedWith = (viewerCount: number) => {
      const lives = data.live.map((l) => ({ ...l, viewerCount }));
      renderList(root, { kind: "ok", data: { ...data, live: lives } }, handlers());
      return root.querySelector(".campfire__ground")?.getAttribute("data-seated");
    };
    expect(seatedWith(0)).toBe("0");
    expect(seatedWith(3)).toBe("3");
    expect(seatedWith(9)).toBe("5");
    expect(root.querySelector(".home--live")).not.toBeNull();
    // 타는 불이 없으면 큰 인사를 그대로 둔다
    renderList(root, { kind: "ok", data: { ...data, live: [] } }, handlers());
    expect(root.querySelector(".home--live")).toBeNull();
  });

  it("카드를 누르면 해당 방송으로 처리기를 부른다", () => {
    const h = handlers();
    renderList(root, { kind: "ok", data: parseBroadcastList(sampleResponse) }, h);
    (root.querySelector("[data-live-id='3']") as HTMLElement).click();
    (root.querySelector("[data-recorded-id='1']") as HTMLElement).click();
    expect(h.onOpenLive).toHaveBeenCalledWith(expect.objectContaining({ id: 3 }));
    expect(h.onOpenRecorded).toHaveBeenCalledWith(expect.objectContaining({ id: 1 }));
  });

  it("라이브마다 브라우저로 열기 버튼이 있고 누르면 그 라이브로 처리기를 부른다", () => {
    const h = handlers();
    renderList(root, { kind: "ok", data: parseBroadcastList(sampleResponse) }, h);
    const browser = [...root.querySelectorAll("button")].find((b) => b.textContent === "브라우저로 열기")!;
    browser.click();
    expect(h.onOpenLiveInBrowser).toHaveBeenCalledWith(expect.objectContaining({ id: 3 }));
    expect(h.onOpenLive).not.toHaveBeenCalled();
  });

  it("제목에 HTML을 넣어도 글자로 보인다", () => {
    const data = parseBroadcastList(sampleResponse);
    data.recorded[0].title = "<img src=x onerror=alert(1)>위험";
    renderList(root, { kind: "ok", data }, handlers());
    expect(root.querySelector("img")).toBeNull();
    expect(root.textContent).toContain("<img src=x onerror=alert(1)>위험");
  });

  it("방송이 없으면 줄마다 안내를 쓴다", () => {
    renderList(root, { kind: "ok", data: { live: [], recorded: [] } }, handlers());
    expect(root.textContent).toContain("아직 타는 불이 없어요");
    expect(root.textContent).toContain("아직 다시 보기가 없어요");
  });

  it("빈 줄의 불 피우기·다시 보기 올리기는 서버 웹 화면 경로로 처리기를 부른다", () => {
    const h = handlers();
    renderList(root, { kind: "ok", data: { live: [], recorded: [] } }, h);
    const button = (text: string) => [...root.querySelectorAll("button")].find((b) => b.textContent === text)!;
    button("불 피우기").click();
    button("다시 보기 올리기").click();
    expect(h.onOpenWeb).toHaveBeenNthCalledWith(1, "/live/new", "불 피우기");
    expect(h.onOpenWeb).toHaveBeenNthCalledWith(2, "/broadcasts/new", "다시 보기 올리기");
  });

  it("Android 앱(송출 없음)에서는 빈 불가에 불 피우기를 권하지 않는다", () => {
    renderList(root, { kind: "ok", data: { live: [], recorded: [] } }, handlers(), false);
    const texts = [...root.querySelectorAll("button")].map((b) => b.textContent);
    expect(texts).not.toContain("불 피우기");
    expect(root.textContent).toContain("누군가 불을 피우면 여기에 보여요.");
    // 첫 화면 문장도 불을 피우라고 권하지 않는다(버튼이 없는데 "불을 피우고"라고 하면 찾게 된다)
    expect(root.textContent).not.toContain("불을 피우고");
    expect(root.querySelector(".home-hero p")?.textContent).toBe("불이 켜지면 불가에 둘러앉아 같이 봐요.");
  });

  it("타는 중 배지의 타닥이는 머리글·장작 위와 같은 새 타닥이(mascotFace)이고 배지 크기 클래스를 단다", () => {
    renderList(root, { kind: "ok", data: parseBroadcastList(sampleResponse) }, handlers());
    const mark = root.querySelector(".badge-live svg");
    expect(mark, "타는 중 배지에서 타닥이 svg 를 찾지 못했어요").not.toBeNull();
    // brand-mascot--face: 새 타닥이(속불과 얼굴), badge-mark: 16px 크기. 빠지면 배지 안에서 크기가 풀린다
    expect(mark!.classList.contains("brand-mascot--face")).toBe(true);
    expect(mark!.classList.contains("badge-mark")).toBe(true);
    // 기본 표정: 미소 선이 있다(배지 CSS 가 남기는 두 디테일 중 하나)
    expect(mark!.querySelector(".brand-mascot__line")).not.toBeNull();
  });

  /**
   * 모닥불 안에서는 자식 순서가 곧 겹치는 순서다: 몸 → 장작 → 손발. 손발이 장작보다 앞서면 장작 뒤로 숨어
   * 다시 서 있는 것처럼 보이는데, 그림 데이터 테스트로는 잡히지 않는다(#166).
   * 불티 개수는 표정마다 달라(타는 불 3개, 불 없음 0개) 전체 목록 대신 셋의 앞뒤만 비교한다.
   */
  it.each([
    ["라이브가 있을 때", parseBroadcastList(sampleResponse)],
    ["타는 불이 없을 때", { live: [], recorded: [] }],
  ])("%s 장작 위 타닥이는 몸, 장작, 손발 순서로 겹쳐 손발이 장작 앞에 온다", (_, data) => {
    renderList(root, { kind: "ok", data }, handlers());
    const fire = root.querySelector(".campfire__fire");
    expect(fire, "모닥불(.campfire__fire)을 찾지 못했어요").not.toBeNull();
    const children = [...fire!.children];
    const at = (selector: string) => children.findIndex((c) => c.matches(selector));
    const [body, logs, limbs] = [at(".campfire__mascot"), at(".camp-logs"), at(".campfire__limbs")];
    expect([body, logs, limbs].every((i) => i >= 0), "몸·장작·손발 중 빠진 것이 있어요").toBe(true);
    expect(body).toBeLessThan(logs);
    expect(logs).toBeLessThan(limbs);
  });

  it("옆에 앉기를 누르면 첫 라이브로 onOpenLive 를 부른다", () => {
    const h = handlers();
    renderList(root, { kind: "ok", data: parseBroadcastList(sampleResponse) }, h);
    [...root.querySelectorAll("button")].find((b) => b.textContent === "옆에 앉기")!.click();
    expect(h.onOpenLive).toHaveBeenCalledWith(expect.objectContaining({ id: 3 }));
    expect(h.onOpenLiveInBrowser).not.toHaveBeenCalled();
  });

  it("라이브가 둘 이상이면 첫 라이브는 큰 화면, 나머지는 다른 불가 카드로 한 번씩만 나온다", () => {
    const data = parseBroadcastList(sampleResponse);
    // 방송 중 라이브를 하나 더 둔다(픽스처의 두 번째 라이브는 종료라 목록에 안 나온다)
    data.live.push({ ...data.live[0], id: 7, title: "두 번째 불", ownerNickname: "다른이", viewerCount: 1 });
    const h = handlers();
    renderList(root, { kind: "ok", data }, h);

    const ids = [...root.querySelectorAll("[data-live-id]")].map((el) => el.getAttribute("data-live-id"));
    // 큰 화면 1(id 3) + 다른 불가 1(id 7). 첫 라이브가 다른 불가에 또 나오면 안 된다
    expect(ids).toEqual(["3", "7"]);
    expect(root.querySelector(".campfire__others h3")?.textContent).toBe("다른 불가");
    expect(root.querySelector(".campfire__count")?.textContent).toBe("2곳");

    (root.querySelector(".campfire__others [data-live-id='7']") as HTMLElement).click();
    expect(h.onOpenLive).toHaveBeenCalledWith(expect.objectContaining({ id: 7 }));
  });

  it("시각은 화면 글자(서울 시간)와 기계가 읽는 datetime(ISO)을 함께 단다", () => {
    renderList(root, { kind: "ok", data: parseBroadcastList(sampleResponse) }, handlers());
    const time = root.querySelector("[data-recorded-id='2'] time") as HTMLTimeElement;
    expect(time.textContent).toBe("2026-11-22 10:03");
    expect(time.dateTime).toBe("2026-11-22T01:03:00.000Z");
  });

  it("불러오지 못하면 안내와 다시 시도 버튼, 누르면 onRetry", () => {
    const h = handlers();
    renderList(root, { kind: "error", message: "서버에 연결하지 못했습니다." }, h);
    expect(root.textContent).toContain("서버에 연결하지 못했습니다.");
    const retry = [...root.querySelectorAll("button")].find((b) => b.textContent === "다시 시도");
    retry!.click();
    expect(h.onRetry).toHaveBeenCalled();
  });

  it("처음 불러오는 중에는 불러오는 중 안내", () => {
    renderList(root, { kind: "loading" }, handlers());
    expect(root.textContent).toContain("불러오는 중");
  });
});
