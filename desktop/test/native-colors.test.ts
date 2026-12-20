import { describe, expect, it } from "vitest";
// 실행하지 않고 글자로 읽는다(Vite raw). Node fs 를 쓰지 않아 tsconfig 에 Node 타입을 더하지 않아도 된다
import tokensCss from "../../src/main/resources/static/css/tokens.css?raw";
import libRs from "../src-tauri/src/lib.rs?raw";
import iosRefreshRs from "../src-tauri/src/ios_refresh.rs?raw";
import launchScreen from "../src-tauri/gen/apple/LaunchScreen.storyboard?raw";
import appIcon from "../app-icon.svg?raw";

/**
 * 네이티브 쪽에 손으로 옮겨 적은 색이 웹 tokens.css 와 같은지 본다.
 *
 * 앱 화면(styles.css)은 tokens.css 를 그대로 불러오므로 토큰을 바꾸면 자동으로 따라간다. 하지만 CSS 를 읽을 수 없는 곳
 * (Rust 의 창·웹뷰 바탕색, iOS 실행 화면, 당겨서 새로 고침 스피너, 앱 아이콘)은 16진수 사본이라 따라가지 않는다.
 * 어긋나면 iOS 에서 실행 화면 → 앱으로 넘어갈 때 깜박이거나 상태 표시줄 띠 색이 달라진다.
 * 주석("같이 바꿔 주세요")은 약속일 뿐이라, 이 테스트가 토큰만 바뀐 PR 을 붙잡는다.
 * (desktop.yml 의 경로 필터에 tokens.css 가 있어서 토큰만 바뀌어도 이 테스트가 돈다.)
 */

type Rgb = [number, number, number];

/** tokens.css 에서 `--<name>: oklch(L% C h)` 를 찾아 [L(0~1), C, h(도)] 로 돌려준다. */
function oklchToken(name: string): [number, number, number] {
  const m = tokensCss.match(new RegExp(`--${name}:\\s*oklch\\(([\\d.]+)%\\s+([\\d.]+)\\s+([\\d.]+)\\)`));
  if (!m) throw new Error(`tokens.css 에 --${name} oklch 값이 없어요`);
  return [Number(m[1]) / 100, Number(m[2]), Number(m[3])];
}

/**
 * OKLCH 를 sRGB 0~255 정수로 바꾼다. 브라우저가 화면에 칠하는 값과 같은 식이다
 * (Björn Ottosson 의 OKLab 정의: https://bottosson.github.io/posts/oklab/).
 * 라이브러리(culori 등)를 들이는 대신 식 몇 줄로 끝나서 직접 둔다.
 */
function oklchToRgb([l, c, hDeg]: [number, number, number]): Rgb {
  // 극좌표(채도·색상각) → 직교 좌표(a, b)
  const h = (hDeg * Math.PI) / 180;
  const a = c * Math.cos(h);
  const b = c * Math.sin(h);
  // OKLab → LMS(세제곱근 상태) → LMS
  const l_ = (l + 0.3963377774 * a + 0.2158037573 * b) ** 3;
  const m_ = (l - 0.1055613458 * a - 0.0638541728 * b) ** 3;
  const s_ = (l - 0.0894841775 * a - 1.291485548 * b) ** 3;
  // LMS → 선형 sRGB
  const linear = [
    4.0767416621 * l_ - 3.3077115913 * m_ + 0.2309699292 * s_,
    -1.2684380046 * l_ + 2.6097574011 * m_ - 0.3413193965 * s_,
    -0.0041960863 * l_ - 0.7034186147 * m_ + 1.707614701 * s_,
  ];
  // 선형 → 감마 보정 sRGB. 화면 밖 색은 sRGB 끝으로 자른다(브라우저도 sRGB 화면에서는 그렇게 보인다)
  return linear.map((x) => {
    const v = x <= 0.0031308 ? 12.92 * x : 1.055 * x ** (1 / 2.4) - 0.055;
    return Math.round(Math.min(1, Math.max(0, v)) * 255);
  }) as Rgb;
}

/** 16진수 `#rrggbb` 표기. 실패 메시지와 아이콘 SVG 비교에 쓴다. */
function hex(rgb: Rgb): string {
  return `#${rgb.map((n) => n.toString(16).padStart(2, "0")).join("")}`;
}

/**
 * 두 색이 채널마다 1 이내로 같은지 본다.
 * 사본은 사람이 반올림해서 적으므로(예: 0.0667) 마지막 자리 차이는 같은 색으로 친다
 */
function expectSameColor(actual: Rgb, expected: Rgb, where: string) {
  const close = actual.every((v, i) => Math.abs(v - expected[i]) <= 1);
  expect(close, `${where}: ${hex(actual)} 이(가) tokens.css 의 ${hex(expected)} 와 달라요`).toBe(true);
}

const paper = oklchToRgb(oklchToken("color-paper"));

describe("네이티브 색 사본과 tokens.css", () => {
  it("변환 식이 tokens.css 주석에 적힌 16진수와 맞는다(식 자체 확인)", () => {
    // 주석에 16진수가 함께 적힌 토큰 두 개로 변환 함수부터 검증한다. 이게 틀리면 아래 비교가 모두 의미 없다
    expect(hex(oklchToRgb(oklchToken("color-muted")))).toBe("#b8a99a");
    expect(hex(oklchToRgb(oklchToken("color-accent-ink")))).toBe("#1a0f08");
  });

  it("lib.rs 의 앱 배경색(APP_BACKGROUND_RGB)이 --color-paper 와 같다", () => {
    const m = libRs.match(/APP_BACKGROUND_RGB:\s*\(u8, u8, u8\)\s*=\s*\(0x(\w\w), 0x(\w\w), 0x(\w\w)\)/);
    expect(m, "lib.rs 에서 APP_BACKGROUND_RGB 를 찾지 못했어요").not.toBeNull();
    expectSameColor(m!.slice(1, 4).map((s) => parseInt(s, 16)) as Rgb, paper, "lib.rs APP_BACKGROUND_RGB");
  });

  it("iOS 실행 화면(LaunchScreen.storyboard) 바탕이 --color-paper 와 같다", () => {
    const m = launchScreen.match(/key="backgroundColor" red="([\d.]+)" green="([\d.]+)" blue="([\d.]+)"/);
    expect(m, "LaunchScreen.storyboard 에서 backgroundColor 를 찾지 못했어요").not.toBeNull();
    // storyboard 는 0~1 실수로 적는다
    const rgb = m!.slice(1, 4).map((s) => Math.round(Number(s) * 255)) as Rgb;
    expectSameColor(rgb, paper, "LaunchScreen.storyboard backgroundColor");
  });

  it("당겨서 새로 고침 스피너(ios_refresh.rs) 색이 --color-muted 와 같다", () => {
    const m = iosRefreshRs.match(
      /colorWithRed: ([\d.]+)_f64 \/ 255\.0,\s*green: ([\d.]+)_f64 \/ 255\.0,\s*blue: ([\d.]+)_f64 \/ 255\.0/,
    );
    expect(m, "ios_refresh.rs 에서 스피너 색을 찾지 못했어요").not.toBeNull();
    expectSameColor(m!.slice(1, 4).map(Number) as Rgb, oklchToRgb(oklchToken("color-muted")), "ios_refresh.rs 스피너");
  });

  it("앱 아이콘(app-icon.svg)이 바탕·하늘·불꽃 토큰 색을 쓴다", () => {
    // 아이콘은 SVG 라 tokens.css 를 불러올 수 없다. 토큰이 바뀌면 아이콘도 다시 그려야 한다는 신호로 쓴다
    const iconHexes = new Set((appIcon.match(/#[0-9a-fA-F]{6}/g) ?? []).map((s) => s.toLowerCase()));
    for (const name of ["color-paper", "color-night-top", "color-accent"]) {
      const want = hex(oklchToRgb(oklchToken(name)));
      expect(iconHexes.has(want), `app-icon.svg 에 --${name}(${want}) 색이 없어요`).toBe(true);
    }
  });
});
