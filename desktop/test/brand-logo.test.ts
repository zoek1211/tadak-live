import { describe, expect, it } from "vitest";
// 실행하지 않고 글자로 읽는다(Vite raw). 앱 머리글 로고는 index.html 에 직접 적힌 SVG 라 이렇게 읽어야 비교할 수 있다
import indexHtml from "../index.html?raw";
import { faceBase, type ArtNode } from "../src/art-data";

/**
 * 앱 머리글 로고(desktop/index.html 의 #brand svg)가 웹 머리글 로고와 같은 타닥이인지 본다.
 *
 * 로고 SVG 는 웹 layout.html 의 mascotFace(.., 'base') 조각을 손으로 옮긴 복사본이다. art-data.ts 의 faceBase 는
 * 같은 조각에서 스크립트(scripts/gen-art.mjs)로 만든 데이터라, 둘을 비교하면 웹 얼굴을 바꾸고 이 복사본을 잊었을 때
 * 테스트가 알려 준다(docs/tadagi.md 목록에만 기대지 않는다).
 */

/** 비교용 모양: 태그, 속성(바깥 svg 의 class 는 쓰는 곳이 정하므로 뺀다), 자식. 속성 순서는 무시한다 */
type Shape = { tag: string; attrs: Record<string, string>; children: Shape[] };

/** 그림 데이터(ArtNode)를 비교용 모양으로 바꾼다 */
function fromArt([tag, attrs, children]: ArtNode): Shape {
  return { tag, attrs: { ...attrs }, children: children.map(fromArt) };
}

/** DOM 요소를 비교용 모양으로 바꾼다. 바깥 svg 의 class 는 배치용(brand-mark 등)이라 뺀다 */
function fromDom(el: Element, outer = true): Shape {
  const attrs: Record<string, string> = {};
  for (const a of Array.from(el.attributes)) {
    if (outer && a.name === "class") continue;
    attrs[a.name] = a.value;
  }
  return { tag: el.tagName.toLowerCase(), attrs, children: Array.from(el.children).map((c) => fromDom(c, false)) };
}

/**
 * index.html 의 로고 svg. 없으면 두 테스트 모두 같은 이유로 실패하게 여기서 한 번만 확인한다
 * (svg! 로 넘기면 "Cannot read properties of null" 이 나서 진짜 이유가 묻힌다)
 */
function brandSvg(): Element {
  const svg = new DOMParser().parseFromString(indexHtml, "text/html").querySelector("#brand svg");
  if (!svg) throw new Error("index.html 에서 #brand svg 를 찾지 못했어요");
  return svg;
}

describe("앱 머리글 로고", () => {
  it("웹 머리글과 같은 큰 판 기본 표정(faceBase)이다", () => {
    // toEqual 은 객체 키 순서를 따지지 않으므로 속성 순서가 달라도 같은 그림이면 통과한다
    expect(fromDom(brandSvg())).toEqual(fromArt(faceBase));
  });

  it("타닥이 클래스와 로고 크기 클래스를 함께 단다", () => {
    // brand-mascot(색), brand-mascot--face(큰 판), brand-mark(36px·hover 회전)
    expect(brandSvg().getAttribute("class")?.split(" ")).toEqual(["brand-mascot", "brand-mascot--face", "brand-mark"]);
  });
});
