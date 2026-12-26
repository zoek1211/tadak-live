/**
 * 캠프장 장면의 별과 소나무 숲을 만들어 웹 템플릿(fragments/camp.html)의 stars, treeline 조각을 바꿔 쓴다.
 *
 * 왜 스크립트인가: 나무와 별이 수백 개라 손으로 고칠 수 없다. 난수 시드가 고정이라 다시 돌려도 같은 그림이 나온다.
 * 색은 여기 적지 않는다: class 만 붙이고 tokens.css 의 색을 app.css(웹)와 styles.css(앱)가 칠한다.
 *
 * 사용: desktop/ 에서 `node scripts/gen-camp.mjs && node scripts/gen-art.mjs` (앱 그림 데이터까지 함께 맞춘다)
 */
import { readFileSync, writeFileSync } from "node:fs";
import { join } from "node:path";

const file = join(import.meta.dirname, "..", "..", "src/main/resources/templates/fragments/camp.html");

let seed = 11;
/** 시드가 고정된 난수(a 이상 b 미만) */
const rand = (a = 0, b = 1) => {
  seed = (seed * 16807) % 2147483647;
  return a + ((b - a) * seed) / 2147483647;
};
const n1 = (v) => +v.toFixed(1);

/** 가지가 처진 소나무 한 그루. 밑동 가운데가 (0,0), 높이 100. 아래로 갈수록 가지가 넓다 */
function pine(tiers) {
  const boughs = [];
  for (let i = 1; i <= tiers; i++) {
    const y = -100 + (94 * i) / tiers;
    const w = 27 * (0.16 + (0.84 * i) / tiers) * rand(0.9, 1.08);
    boughs.push({ y, w, inner: w * 0.5 });
  }
  // 오른쪽 윤곽을 위에서 아래로 그린 뒤, 같은 점을 왼쪽으로 뒤집어 아래에서 위로 닫는다
  let d = "M0 -100", x = 0, y = -100;
  for (const b of boughs) {
    d += `Q${n1(x + (b.w - x) * 0.35)} ${n1(y + (b.y - y) * 0.62)} ${n1(b.w)} ${n1(b.y)}L${n1(b.inner)} ${n1(b.y - 3)}`;
    x = b.inner; y = b.y - 3;
  }
  d += "L2 2L-2 2";
  for (let i = boughs.length - 1; i >= 0; i--) {
    const b = boughs[i], up = boughs[i - 1];
    const tx = up ? up.inner : 0, ty = up ? up.y - 3 : -100;
    d += `L${n1(-b.inner)} ${n1(b.y - 3)}L${n1(-b.w)} ${n1(b.y)}Q${n1(-tx - (b.w - tx) * 0.35)} ${n1(ty + (b.y - ty) * 0.62)} ${n1(-tx)} ${n1(ty)}`;
  }
  return d + "Z";
}

const SHAPES = 4;
const pines = Array.from({ length: SHAPES }, (_, i) => `<path id="camp-pine-${i}" d="${pine(4 + i)}"/>`).join("");

/** 심어 둔 소나무 모양 하나를 x 자리에 높이 h 로 세운다 */
const plant = (x, h, base, lit = "") => {
  // 키 큰 나무일수록 가지 단이 많은 모양을 고른다
  const shape = Math.min(SHAPES - 1, Math.max(0, Math.round(h / 60) - 1));
  return `<use href="#camp-pine-${shape}" transform="translate(${Math.round(x)} ${Math.round(base)}) scale(${(h / 100).toFixed(2)})"${lit && ` fill="url(#camp-lit-${lit})"`}/>`;
};

/** 한 줄의 숲. height(가운데에서 떨어진 거리)로 키를 정해, 불이 놓이는 가운데는 낮게 비운다 */
function row({ gap, height, base, lit, name }) {
  let out = "";
  for (let x = -720; x < 2160; x += gap * rand(0.6, 1.35)) {
    const away = Math.abs(x - 720);
    const h = height(away) * rand(0.72, 1.15);
    const y = base + rand(-3, 5);
    if (h < 20) continue;
    // 불에서 가까운 나무만 불 쪽 면이 밝다
    out += plant(x, h, y, away < lit ? `${name}-${x < 720 ? "r" : "l"}` : "");
  }
  return out;
}

const far = row({ gap: 26, height: (d) => 70 + Math.min(60, d * 0.09), base: 262, lit: 0 });
const mid = row({ gap: 52, height: (d) => (d < 230 ? 66 : 100 + Math.min(80, (d - 230) * 0.22)), base: 282, lit: 420, name: "back" });
// 가장 큰 나무(255 × 1.15)도 그림 위 끝(높이 312)에 닿지 않아야 꼭대기가 잘리지 않는다
const front = row({ gap: 98, height: (d) => (d < 300 ? 0 : 150 + Math.min(105, (d - 300) * 0.36)), base: 312, lit: 470, name: "front" });
// 휴대폰은 가운데 480 남짓만 보인다: 그 안에 드는 앞줄 나무를 따로 세운다
const near = plant(498, 190, 312, "front-r") + plant(560, 120, 300, "front-r") + plant(886, 130, 300, "front-l") + plant(946, 205, 312, "front-l");

/** 불 쪽 면이 밝은 채움. name: 나무 줄(back, front), dir: 밝은 면이 오른쪽(r)인지 왼쪽(l)인지 */
const litGradient = (name, dir) =>
  `<linearGradient id="camp-lit-${name}-${dir}" x1="${dir === "r" ? 1 : 0}" x2="${dir === "r" ? 0 : 1}" y1="0" y2="0"><stop offset="0" class="camp-trees__rim"/><stop offset="0.6" class="camp-trees__shade-${name}"/></linearGradient>`;

const treeline = `<svg th:fragment="treeline" class="camp-trees" viewBox="-720 0 2880 360" preserveAspectRatio="xMidYMax slice" aria-hidden="true" focusable="false">
    <defs>${pines}${["back", "front"].flatMap((name) => [litGradient(name, "r"), litGradient(name, "l")]).join("")}<linearGradient id="camp-haze" x1="0" y1="0" x2="0" y2="1"><stop offset="0" class="camp-trees__haze" stop-opacity="0"/><stop offset="0.5" class="camp-trees__haze" stop-opacity="0.45"/><stop offset="1" class="camp-trees__haze" stop-opacity="0"/></linearGradient></defs>
    <g class="camp-trees__far">${far}</g>
    <rect x="-720" y="150" width="2880" height="210" fill="url(#camp-haze)"/>
    <g class="camp-trees__back">${mid}</g>
    <g class="camp-trees__front">${front}</g>
    <g class="camp-trees__front camp-trees__near">${near}</g>
</svg>`;

/** 넓은 화면에서 로고, 메뉴, 큰 제목, "지금 타는 중"이 놓이는 자리: 별이 글자에 붙어 점처럼 보이지 않게 비운다 */
const onText = (x, y) =>
  (x > 370 && x < 1070 && y > 112 && y < 300) || (x > 120 && x < 330 && y < 64) || (x > 690 && y < 68) || (x > 590 && x < 850 && y > 330 && y < 400);

let stars = "", count = 0;
for (let i = 0; i < 150; i++) {
  const x = rand(0, 1440), y = Math.pow(rand(), 1.35) * 420, size = rand();
  if (onText(x, y)) continue;
  // 다섯 중 하나만 크고 밝게, 나머지는 작고 흐리게: 크기 차이가 있어야 하늘이 깊어 보인다
  const bright = size > 0.8;
  const twinkle = bright && count++ % 2 === 0 ? ` class="camp-stars__twinkle" style="animation-delay:${rand(0, 3.5).toFixed(1)}s"` : "";
  stars += `<circle cx="${Math.round(x)}" cy="${Math.round(y)}" r="${(bright ? rand(1.3, 1.8) : rand(0.5, 1)).toFixed(1)}"${bright ? "" : ` opacity="${rand(0.35, 0.7).toFixed(2)}"`}${twinkle}/>`;
}
const starSvg = `<svg th:fragment="stars" class="camp-stars" viewBox="0 0 1440 620" preserveAspectRatio="xMidYMin slice" aria-hidden="true" focusable="false">${stars}</svg>`;

let html = readFileSync(file, "utf8");
for (const [name, svg] of [["stars", starSvg], ["treeline", treeline]]) {
  const re = new RegExp(`<svg th:fragment="${name}"[\\s\\S]*?</svg>`);
  if (!re.test(html)) throw new Error(`camp.html 에 ${name} 조각이 없다`);
  html = html.replace(re, () => svg);
}
writeFileSync(file, html);
console.log(`stars ${starSvg.length}B, treeline ${treeline.length}B`);
