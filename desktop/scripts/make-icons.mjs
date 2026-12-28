/**
 * 앱 아이콘 PNG 를 모두 다시 만든다: 데스크톱·Android 는 app-icon.svg 그대로, iOS 는 그 그림을 꽉 찬 판으로 바꿔서.
 *
 * 왜 iOS 만 다른가: app-icon.svg 는 macOS 식(둥근 타일 + 투명 여백)이다. iOS 는 모서리를 스스로 깎고,
 * App Store 는 큰 아이콘에 알파 채널이 있으면 업로드를 거절한다(오류 90717, #153). 그런데 `tauri icon` 은
 * 그림이 불투명해도 늘 RGBA PNG 로 쓰므로, 꽉 찬 판으로 만든 뒤 flatten-png.swift 로 알파 채널을 없앤다.
 * iOS 용 SVG 는 저장소에 두지 않고 여기서 app-icon.svg 로부터 만든다. 같은 그림을 두 파일에 복사해 두면
 * 한쪽만 고쳐 두 아이콘 표정이 조용히 어긋날 수 있어서다.
 *
 * 웹 favicon.ico 도 여기서 만든다: app-icon.svg 에서 팔다리 묶음(id="limbs")을 뺀 몸만 있는 그림으로.
 * 16px 탭 아이콘에서는 팔다리가 몸 옆의 얼룩처럼 보여서다(#164). apple-touch-icon.png(256px)은 팔다리 판 그대로 복사한다.
 *
 * 사용: desktop/ 에서 `pnpm icons` (macOS 전용: swift 가 필요하다. iOS 빌드도 어차피 Mac 에서만 된다)
 */
import { execFileSync } from "node:child_process";
import { mkdtempSync, readdirSync, readFileSync, writeFileSync, copyFileSync, rmSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";

// desktop/ 폴더: 이 파일(desktop/scripts/) 한 단계 위. 어느 폴더에서 실행해도 같은 파일을 쓴다
const desktop = join(import.meta.dirname, "..");
const iosIconDir = join(desktop, "src-tauri/gen/apple/Assets.xcassets/AppIcon.appiconset");

/** desktop/ 에서 명령을 실행하고 출력을 그대로 보여 준다. 실패하면 예외로 멈춘다 */
function run(cmd, args) {
  execFileSync(cmd, args, { cwd: desktop, stdio: "inherit" });
}

// 1. iOS 용 SVG: 둥근 모서리(rx)를 없애고, viewBox 를 타일 자리(64~960)로 잘라 타일이 1024 칸을 꽉 채우게 한다
const src = readFileSync(join(desktop, "app-icon.svg"), "utf8");
// 바꾸기 "전" 원본에 바꿀 글자가 있는지 본다. 바꾼 뒤만 보면, 원본 rx 가 180 처럼 바뀌었을 때 아무것도 안 바꾸고도
// 통과해 둥근 타일 아이콘이 나온다. 아무 파일도 쓰기 전에 멈춰서 아이콘이 반쯤 바뀐 채로 남지 않게 한다
const tileViewBox = 'viewBox="0 0 1024 1024"';
const tileRadius = / rx="200"/g;
if (!src.includes(tileViewBox) || (src.match(tileRadius) ?? []).length !== 2) {
  throw new Error("app-icon.svg 의 viewBox 나 타일 rect 두 개의 rx 가 예상과 다르다. make-icons.mjs 를 함께 고친다");
}
const iosSvg = src.replace(tileViewBox, 'viewBox="64 64 896 896"').replace(tileRadius, "");

// 몸만 있는 판(웹 favicon.ico 용): 팔다리 묶음을 빼고, 발 때문에 올려 둔 28px 을 되돌려 몸을 타일 가운데(548)에 둔다.
// 바꿀 글자가 없으면 아무 파일도 쓰기 전에 멈춘다(위 iOS 판과 같은 이유)
const limbsGroup = /\n *<g id="limbs"[\s\S]*?<\/g>/;
const raisedBody = 'translate(512 520) scale(30)';
if (!limbsGroup.test(src) || !src.includes(raisedBody)) {
  throw new Error('app-icon.svg 에서 팔다리 묶음(id="limbs")이나 올려 둔 몸(translate(512 520))을 못 찾았다. make-icons.mjs 를 함께 고친다');
}
const bodyOnlySvg = src.replace(limbsGroup, "").replace(raisedBody, "translate(512 548) scale(30)");
const webStatic = join(desktop, "../src/main/resources/static");

// 2. 데스크톱(src-tauri/icons)과 gen/ 의 Android·iOS 아이콘. iOS 는 투명한 판으로 덮어써지므로 3에서 다시 바꾼다
run("pnpm", ["tauri", "icon", "app-icon.svg"]);

const tmp = mkdtempSync(join(tmpdir(), "tadak-icon-"));
try {
  writeFileSync(join(tmp, "app-icon-ios.svg"), iosSvg);
  // 3. -o 로 임시 폴더에 만들면 iOS 아이콘은 <임시>/ios 에 생긴다. 거기서 iOS 것만 가져온다
  run("pnpm", ["tauri", "icon", join(tmp, "app-icon-ios.svg"), "-o", join(tmp, "out")]);
  const pngs = readdirSync(join(tmp, "out/ios")).filter((f) => f.endsWith(".png"));
  for (const f of pngs) copyFileSync(join(tmp, "out/ios", f), join(iosIconDir, f));

  // 4. 알파 채널 제거. 확인은 test/ios-app-icon.test.ts 가 CI 에서 한다
  run("swift", ["scripts/flatten-png.swift", ...pngs.map((f) => join(iosIconDir, f))]);
  console.log(`iOS 아이콘 ${pngs.length}장을 꽉 찬 판, 알파 없이 다시 만들었다`);

  // 5. 웹 파비콘: 몸만 있는 판의 icon.ico, 홈 화면 바로가기는 팔다리 판의 256px 그림
  writeFileSync(join(tmp, "app-icon-body.svg"), bodyOnlySvg);
  run("pnpm", ["tauri", "icon", join(tmp, "app-icon-body.svg"), "-o", join(tmp, "body")]);
  copyFileSync(join(tmp, "body/icon.ico"), join(webStatic, "favicon.ico"));
  copyFileSync(join(desktop, "src-tauri/icons/128x128@2x.png"), join(webStatic, "apple-touch-icon.png"));
  console.log("웹 favicon.ico(몸만)와 apple-touch-icon.png 를 다시 만들었다");
} finally {
  rmSync(tmp, { recursive: true, force: true });
}
