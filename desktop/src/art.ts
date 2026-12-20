/**
 * 장식 그림(art-data.ts)을 실제 SVG 요소로 만든다. 웹 화면과 같은 별·숲·장작·타닥이를 앱에서도 그린다.
 * innerHTML 대신 createElementNS 로 만든다: 사용자 글이 섞이지 않는 고정 그림이지만, 앱 전체의 "innerHTML 금지" 규칙을 예외 없이 지킨다.
 */
import * as data from "./art-data";
import type { ArtNode } from "./art-data";

const SVG_NS = "http://www.w3.org/2000/svg";

/** 그림 데이터 한 덩이를 SVG 요소로 만든다. extraClass 는 바깥 svg 에 붙일 class(배치용) */
function build([tag, attrs, children]: ArtNode, extraClass?: string): SVGElement {
  const node = document.createElementNS(SVG_NS, tag);
  for (const [k, v] of Object.entries(attrs)) {
    // CSP 가 style-src 'self' 라 style 속성(인라인 스타일)은 막힌다. CSSOM(style.cssText)으로 넣으면 허용된다
    if (k === "style") (node as SVGElement).style.cssText = v;
    else node.setAttribute(k, v);
  }
  if (extraClass) node.setAttribute("class", [attrs.class, extraClass].filter(Boolean).join(" "));
  node.append(...children.map((c) => build(c)));
  return node as SVGElement;
}

/** 밤하늘의 별(화면 맨 위, 머리글 뒤까지) */
export const stars = (): SVGElement => build(data.stars);
/** 소나무 숲 두 겹(지금 타는 중 장면 뒤) */
export const treeline = (): SVGElement => build(data.treeline);
/** 엇갈려 쌓은 장작 두 개(타닥이가 이 위에서 탄다) */
export const logs = (): SVGElement => build(data.logs);
/** 타닥이 작은 판("타는 중" 배지). 웹 layout.html 의 mascot 조각과 같다. 머리글 로고는 큰 판이라 index.html 에 따로 있다 */
export const mascot = (extraClass: string): SVGElement => build(data.mascot, `brand-mascot ${extraClass}`);
/** 다시 보기 썸네일 가운데의 재생 표시(웹 list.html 의 replay 썸네일과 같은 모양). 색은 currentColor 를 따른다 */
export const playIcon = (): SVGElement =>
  build([
    "svg",
    { width: "48", height: "48", viewBox: "0 0 24 24", fill: "none", "aria-hidden": "true" },
    [
      ["circle", { cx: "12", cy: "12", r: "11", stroke: "currentColor", "stroke-width": "1.5" }, []],
      ["path", { d: "M10 8.5v7l5.5-3.5L10 8.5Z", fill: "currentColor" }, []],
    ],
  ]);
/** 타닥이 큰 판(장면용). base: 기본 표정, sleepy: 타는 불이 없을 때 */
export const mascotFace = (extraClass: string, mood: "base" | "sleepy"): SVGElement =>
  build(mood === "sleepy" ? data.faceSleepy : data.faceBase, `brand-mascot brand-mascot--face ${extraClass}`);
