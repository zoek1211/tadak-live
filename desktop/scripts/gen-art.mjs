/**
 * 웹 템플릿(fragments/camp.html, fragments/layout.html)의 장식 SVG 를 데스크톱 앱용 데이터(desktop/src/art-data.ts)로 옮긴다.
 *
 * 왜: 앱 목록 화면은 웹 홈과 같은 별·숲·장작·타닥이를 그리는데, 앱은 innerHTML 을 쓰지 않으므로
 * [태그, 속성, 자식] 배열로 바꿔 두고 art.ts 가 createElementNS 로 그린다. 웹 그림을 바꾸면 이 스크립트로 다시 만든다.
 *
 * 사용: desktop/ 에서 `node scripts/gen-art.mjs` (docs/tadagi.md 의 순서를 따른다)
 */
import { readFileSync, writeFileSync } from "node:fs";
import { join } from "node:path";

// 저장소 루트: 이 파일(desktop/scripts/) 두 단계 위. 어느 폴더에서 실행해도 같은 파일을 읽고 쓴다
const root = join(import.meta.dirname, "..", "..");
const camp = readFileSync(`${root}/src/main/resources/templates/fragments/camp.html`, "utf8");
const layout = readFileSync(`${root}/src/main/resources/templates/fragments/layout.html`, "utf8");

/** 아주 작은 XML 파서: 주석을 지우고 태그를 트리로 만든다(이 템플릿들에만 쓰는 용도) */
function parse(src) {
  src = src.replace(/<!--[\s\S]*?-->/g, "");
  const re = /<(\/?)([\w:]+)((?:\s+[\w:-]+="[^"]*")*)\s*(\/?)>/g;
  const top = { children: [] }; const stack = [top]; let m;
  while ((m = re.exec(src))) {
    const [, close, tag, attrStr, self] = m;
    if (close) { stack.pop(); continue; }
    const attrs = {}; for (const a of attrStr.matchAll(/([\w:-]+)="([^"]*)"/g)) attrs[a[1]] = a[2];
    const node = { tag, attrs, children: [] };
    stack.at(-1).children.push(node);
    if (!self) stack.push(node);
  }
  return top.children;
}
function find(nodes, pred) { for (const n of nodes) { if (pred(n)) return n; const r = find(n.children, pred); if (r) return r; } }
/**
 * th:* 속성을 없애고, th:block 은 펼친다. th:switch 블록에서는 Thymeleaf 처럼 한 경우만 고른다:
 * th:case="'<mood>'" 가 있으면 그것, 없으면 th:case="*"(기본 표정).
 * 표정 목록을 여기 따로 적지 않고 템플릿의 th:case 값에서 읽으므로, layout.html 에 표정이 늘어도 고칠 곳이 없다
 */
function clean(n, mood) {
  if (n.tag === "th:block") {
    if ("th:switch" in n.attrs) {
      const chosen =
        n.children.find((c) => c.attrs["th:case"] === `'${mood}'`) ?? n.children.find((c) => c.attrs["th:case"] === "*");
      return chosen ? chosen.children.flatMap((k) => clean(k, mood)) : [];
    }
    return n.children.flatMap((k) => clean(k, mood));
  }
  const attrs = {};
  for (const [k, v] of Object.entries(n.attrs)) if (!k.startsWith("th:")) attrs[k] = v;
  return [[n.tag, attrs, n.children.flatMap((k) => clean(k, mood))]];
}
const campNodes = parse(camp.slice(camp.indexOf("<body>")));
const layoutNodes = parse(layout);
const frag = (nodes, name) => find(nodes, (n) => (n.attrs["th:fragment"] ?? "").startsWith(name));
const out = {
  stars: clean(frag(campNodes, "stars"))[0],
  treeline: clean(frag(campNodes, "treeline"))[0],
  logs: clean(frag(campNodes, "logs"))[0],
  // 장작에 앉은 타닥이의 손발(#164). 장작보다 나중에 그려 손은 장작을 짚고 발은 앞으로 늘어뜨린다
  sitLimbs: clean(frag(campNodes, "sitLimbs"))[0],
  faceBase: clean(frag(layoutNodes, "mascotFace("), "base")[0],
  faceSleepy: clean(frag(layoutNodes, "mascotFace("), "sleepy")[0],
};
// 바깥 svg 의 class 는 쓰는 쪽이 정하므로 템플릿 값(stars, treeline, logs, sitLimbs 는 그대로)만 남긴다
for (const k of ["faceBase", "faceSleepy"]) delete out[k][1].class;
let ts = `/**
 * 웹 화면과 같은 장식 그림 데이터(별, 소나무 숲, 장작, 마스코트 타닥이).
 * 자동 생성 파일: 웹 템플릿 src/main/resources/templates/fragments/camp.html 과 layout.html(mascotFace)에서 옮겼다.
 * 손으로 고치지 말고 웹 그림을 바꾼 뒤 다시 만든다(docs/tadagi.md 참고).
 * 앱은 innerHTML 을 쓰지 않으므로 [태그, 속성, 자식] 배열로 두고 art.ts 가 createElementNS 로 그린다.
 */
export type ArtNode = readonly [tag: string, attrs: Readonly<Record<string, string>>, children: readonly ArtNode[]];

`;
for (const [k, v] of Object.entries(out)) ts += `export const ${k}: ArtNode = ${JSON.stringify(v)};\n\n`;
writeFileSync(`${root}/desktop/src/art-data.ts`, ts.trimEnd() + "\n");
console.log(Object.keys(out).map((k) => `${k}:${JSON.stringify(out[k]).length}`).join(" "));
