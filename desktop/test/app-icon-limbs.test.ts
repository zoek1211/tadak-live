import { describe, expect, it } from "vitest";
// 실행하지 않고 글자로 읽는다(Vite raw). node:fs 는 타입 정의(@types/node)가 이 프로젝트에 없어 다른 테스트처럼 이렇게 읽는다
import appIconSvg from "../app-icon.svg?raw";
import layoutHtml from "../../src/main/resources/templates/fragments/layout.html?raw";

/**
 * 앱 아이콘(app-icon.svg)의 팔다리가 웹 타닥이의 서 있는 자세(layout.html 의 mascotPose, pose 'a')와 같은지 본다.
 *
 * 아이콘 변환기(resvg)는 CSS 변수를 못 읽어 아이콘은 웹 조각을 쓰지 못하고 좌표를 손으로 옮겨 적는다.
 * 문서(docs/tadagi.md)의 "함께 고친다"는 사람이 잊을 수 있어, 한쪽만 고치면 이 테스트가 알려 준다(#165 리뷰).
 */

/** 비교할 타원 모양. 색(fill, class)은 두 파일이 칠하는 방식이 달라 뺀다 */
type Oval = { cx: string; cy: string; rx: string; ry: string; transform: string };

/** 글자에서 <ellipse .../> 태그들을 모양으로 뽑는다. skip 이 참인 태그(인사 자세의 팔 등)는 뺀다 */
function ovals(src: string, skip: (tag: string) => boolean = () => false): Oval[] {
  return [...src.matchAll(/<ellipse\b[^>]*>/g)]
    .map((m) => m[0])
    .filter((tag) => !skip(tag))
    .map((tag) => {
      const attr = (name: string) => tag.match(new RegExp(`\\s${name}="([^"]*)"`))?.[1] ?? "";
      return { cx: attr("cx"), cy: attr("cy"), rx: attr("rx"), ry: attr("ry"), transform: attr("transform") };
    });
}

/** 한 덩어리 글자를 시작 표시부터 끝 표시까지 자른다. 없으면 왜 실패했는지 바로 알 수 있게 멈춘다 */
function between(src: string, start: string, end: string, what: string): string {
  const i = src.indexOf(start);
  const j = src.indexOf(end, i);
  if (i < 0 || j < 0) throw new Error(`${what} 을(를) 찾지 못했어요`);
  return src.slice(i, j);
}

describe("앱 아이콘 팔다리", () => {
  it("웹 mascotPose 의 서 있는 자세(a)와 같은 타원 네 개다", () => {
    // 웹: mascotPose 조각에서 얼굴(안쪽 mascotFace)을 끼우기 전까지가 팔다리다. 인사 자세(th:case 'b')의 팔은 뺀다
    const pose = between(layoutHtml, 'th:fragment="mascotPose(', "th:insert=", "mascotPose 조각");
    const web = ovals(pose, (tag) => tag.includes(`th:case="'b'"`));
    // 아이콘: id="limbs" 묶음
    const icon = ovals(between(appIconSvg, 'id="limbs"', "</g>", 'app-icon.svg 의 id="limbs" 묶음'));

    expect(web).toHaveLength(4);
    // 그리는 순서는 달라도 같은 그림이면 통과하도록 정렬해서 비교한다
    const sorted = (list: Oval[]) => [...list].sort((a, b) => JSON.stringify(a).localeCompare(JSON.stringify(b)));
    expect(sorted(icon)).toEqual(sorted(web));
  });
});
