/**
 * 빌드된 앱 CSS(dist/assets/*.css)가 최소 지원 WebKit(iOS 15.0, macOS 11)에서 색을 잃지 않는지 확인한다.
 *
 * 왜 필요한가: 앱은 웹 tokens.css 의 oklch() 색을 그대로 불러오고, vite.config.ts 의 `build.cssTarget: ["safari14"]`
 * 덕분에 Lightning CSS 가 빌드 때 oklch 를 color(display-p3 …)·lab() 로 바꿔 쓴다. 이 변환이 조용히 꺼지면
 * (설정 삭제, Vite·Lightning CSS 업데이트) `vite build` 는 그대로 성공하지만 옛 WebKit 에서는 색이 통째로 빠진다.
 * "빌드가 성공했다"와 "빌드 결과가 맞다"는 다른 확인이라, 결과물을 직접 읽어 본다.
 *
 * 무엇을 막는가: 결과물에 `oklch(` 가 한 글자라도 남으면 실패한다. 변환이 제대로 되면 0개다
 * (최신 브라우저용 값은 `@supports (color: lab(...))` 안의 lab() 으로 나온다).
 *
 * 알고 두는 것(실패로 치지 않는다):
 * - `overflow-x: clip`(Safari 16+): 옛 WebKit 은 이 줄만 무시한다. 넘치는 내용이 없으면 차이가 없다.
 * - `color-mix()`(Safari 16.2+): `::selection` 배경에만 쓴다. 옛 WebKit 은 기본 선택 색을 보여 준다.
 *
 * 사용: `pnpm build` 끝에 자동으로 돈다(package.json). 따로 돌릴 때는 desktop/ 에서 `node scripts/check-css-compat.mjs`.
 */
import { readdirSync, readFileSync } from "node:fs";
import { join } from "node:path";

const dir = join(import.meta.dirname, "..", "dist", "assets");
const files = readdirSync(dir).filter((f) => f.endsWith(".css"));

// 빌드가 CSS 를 하나도 안 냈다면 검사할 것이 없다는 뜻이 아니라 빌드가 잘못된 것이다
if (files.length === 0) {
  console.error(`check-css-compat: ${dir} 에 CSS 파일이 없어요. 먼저 vite build 를 돌려 주세요.`);
  process.exit(1);
}

let failed = false;
for (const file of files) {
  const css = readFileSync(join(dir, file), "utf8");
  const count = css.match(/oklch\(/g)?.length ?? 0;
  if (count > 0) {
    failed = true;
    // 어디에 남았는지 앞뒤 몇 글자를 보여 줘야 고칠 곳을 찾기 쉽다
    const at = css.indexOf("oklch(");
    console.error(`check-css-compat: ${file} 에 변환되지 않은 oklch( 가 ${count}개 남았어요.`);
    console.error(`  예: …${css.slice(Math.max(0, at - 60), at + 40)}…`);
  }
}

if (failed) {
  console.error("vite.config.ts 의 build.cssTarget(safari14)이 그대로 있는지, Vite 업데이트로 변환 방식이 바뀌지 않았는지 확인해 주세요.");
  process.exit(1);
}
console.log(`check-css-compat: ${files.length}개 CSS 파일에 oklch( 가 남지 않았어요.`);
