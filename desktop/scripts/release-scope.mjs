/**
 * 바뀐 파일 목록을 보고 desktop.yml 이 앱 빌드(native)와 GitHub Release(release)를 할지 정한다.
 *
 * 왜 워크플로 밖에 두는가: 판정이 틀려도 빨간불이 뜨지 않고 조용히 "건너뜀"이 된다. 그래서 git 없이
 * 파일 목록만으로 테스트할 수 있게 뺐다(test/release-scope.test.ts). 목록을 구하는 일(git)은 워크플로가 한다.
 *
 * 사용: `node scripts/release-scope.mjs <pull_request|push>` 에 파일 목록(저장소 루트 기준, 한 줄에 하나)을
 * 표준 입력으로 준다. `native=…`, `release=…` 두 줄을 GITHUB_OUTPUT 형식으로 출력한다.
 */
import { readFileSync, realpathSync } from "node:fs";
import { pathToFileURL } from "node:url";

/**
 * 릴리스할 이유가 되는 경로. desktop.yml 의 on.push.paths 와 같아야 한다(테스트가 비교한다).
 * `/**` 로 끝나면 폴더 전체, 아니면 그 파일 하나다.
 */
export const RELEASE_PATHS = [
  "desktop/**",
  ".github/workflows/desktop.yml",
  "src/main/resources/static/css/tokens.css",
  "src/main/resources/static/css/base.css",
];

/**
 * PR 에서 Windows·macOS 앱 빌드를 돌릴 경로(앱 껍데기).
 * 화면 코드(src/, index.html 등)는 Rust 빌드를 깨뜨릴 수 없고 check 작업의 '화면 빌드'로 확인되므로 없다.
 * vite.config.ts·tsconfig.json 도 같은 이유로 없다. 앱 번들에 영향을 주는 설정을 다른 파일에 두면 여기에 더한다.
 * check-macos-media.sh 는 build 작업이 돌리는 검사라, 이것만 고친 PR 에서도 빌드해 실제로 돌려 본다. 다른 scripts/ 는
 * build 작업이 쓰지 않으므로 폴더째 넣지 않는다.
 */
const NATIVE_PATHS = [
  "desktop/src-tauri/**",
  "desktop/package.json",
  "desktop/pnpm-lock.yaml",
  "desktop/scripts/check-macos-media.sh",
  ".github/workflows/desktop.yml",
];

/**
 * iOS·Android 전용 파일. Windows(nsis)·macOS(dmg) 번들에 들어가지도, 읽히지도 않는다:
 * Xcode·Gradle 프로젝트와, 모바일 빌드에서만 병합되는 설정.
 * capabilities/mobile.json 은 넣지 않는다: tauri-build 가 데스크톱 빌드에서도 capabilities/ 전체를 검사한다.
 */
const MOBILE_ONLY_PATHS = [
  "desktop/src-tauri/gen/apple/**",
  "desktop/src-tauri/gen/android/**",
  "desktop/src-tauri/Info.ios.plist",
  "desktop/src-tauri/tauri.ios.conf.json",
  "desktop/src-tauri/tauri.android.conf.json",
];

/**
 * 테스트는 설치 파일에 들어가지 않는다. iOS 설정 변경은 대개 test/ios-release-settings.test.ts 와 같이
 * 바뀌므로(#151, #158), 빼지 않으면 iOS 전용 병합이 거의 걸러지지 않는다.
 */
const TEST_PATHS = ["desktop/test/**"];

/** 파일이 경로 목록 중 하나에 걸리는지 본다. */
function matches(file, paths) {
  return paths.some((path) => (path.endsWith("/**") ? file.startsWith(path.slice(0, -2)) : file === path));
}

/**
 * 앱 빌드와 릴리스를 할지 정한다.
 *
 * - PR: 앱 껍데기가 바뀌었을 때만 빌드한다. 릴리스는 하지 않는다.
 * - push: 빌드는 항상 한다(iOS 전용 변경이 데스크톱 패키징을 깨뜨리는 드문 경우를 잡는 안전망).
 *   릴리스는 설치 파일에 영향이 있을 때만 한다. PR 의 빌드 조건과 달리 화면 코드만 바뀌어도 해당한다.
 */
export function decide(event, files) {
  const desktopFiles = files.filter((file) => !matches(file, MOBILE_ONLY_PATHS));
  if (event === "pull_request") {
    return { native: desktopFiles.some((file) => matches(file, NATIVE_PATHS)), release: false };
  }
  if (event === "push") {
    return {
      native: true,
      release: desktopFiles.some((file) => matches(file, RELEASE_PATHS) && !matches(file, TEST_PATHS)),
    };
  }
  // 모르는 이벤트를 "건너뜀"으로 넘기지 않고 작업을 실패시킨다
  throw new Error(`판정할 수 없는 이벤트: ${event}`);
}

// 직접 실행할 때만 입력을 읽는다. 테스트가 import 할 때는 돌지 않는다.
// import.meta.url 은 심볼릭 링크를 푼 경로라 argv[1] 도 풀어서 비교한다. 다르면 아무 출력 없이 성공해 빌드·릴리스가 조용히 빠진다
if (process.argv[1] && import.meta.url === pathToFileURL(realpathSync(process.argv[1])).href) {
  const files = readFileSync(0, "utf8").split("\n").filter(Boolean);
  const { native, release } = decide(process.argv[2], files);
  console.log(`native=${native}\nrelease=${release}`);
}
