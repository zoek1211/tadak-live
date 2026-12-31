import { describe, expect, it } from "vitest";
import { decide, RELEASE_PATHS } from "../scripts/release-scope.mjs";
// 실행하지 않고 글자로 읽는다(Vite raw)
import workflow from "../../.github/workflows/desktop.yml?raw";

/** #151 이 바꾼 파일: iOS 전용 설정과 그 테스트·문서 */
const IOS_ONLY = [
  "desktop/src-tauri/Info.ios.plist",
  "desktop/src-tauri/gen/apple/tadak-live-desktop_iOS/Info.plist",
  "desktop/src-tauri/tauri.ios.conf.json",
  "desktop/test/ios-release-settings.test.ts",
  "docs/release/ios.md",
];

/** 데스크톱 CI 가 언제 빌드하고 언제 릴리스하는지(#156). 판정이 틀려도 CI 는 초록불이라 여기서 지킨다. */
describe("데스크톱 빌드·릴리스 판정", () => {
  it.each([
    ["iOS 전용", IOS_ONLY, false],
    ["Android 전용", ["desktop/src-tauri/gen/android/app/build.gradle.kts", "desktop/src-tauri/tauri.android.conf.json"], false],
    ["테스트만", ["desktop/test/app.test.ts"], false],
    ["데스크톱과 상관없는 파일만", ["README.md", "src/main/resources/static/css/player.css"], false],
    ["바뀐 파일 없음", [], false],
    ["화면 코드", ["desktop/src/app.ts"], true],
    ["Rust 코드", ["desktop/src-tauri/src/lib.rs"], true],
    ["데스크톱도 읽는 모바일 권한 파일", ["desktop/src-tauri/capabilities/mobile.json"], true],
    ["웹과 함께 쓰는 색", ["src/main/resources/static/css/tokens.css"], true],
    ["iOS 와 화면 코드가 섞임", [...IOS_ONLY, "desktop/src/app.ts"], true],
  ])("main 푸시, %s: 빌드는 하고 릴리스는 여부만 거른다", (_name, files, release) => {
    expect(decide("push", files)).toEqual({ native: true, release });
  });

  it.each([
    ["iOS 전용", IOS_ONLY, false],
    ["화면 코드만", ["desktop/src/app.ts"], false],
    ["Rust 코드", ["desktop/src-tauri/src/lib.rs"], true],
    ["의존성", ["desktop/pnpm-lock.yaml"], true],
    ["워크플로", [".github/workflows/desktop.yml"], true],
    ["빌드 작업이 돌리는 검사 스크립트", ["desktop/scripts/check-macos-media.sh"], true],
    ["빌드 작업이 쓰지 않는 스크립트", ["desktop/scripts/gen-art.mjs"], false],
  ])("PR, %s: 껍데기가 바뀔 때만 빌드하고 릴리스는 하지 않는다", (_name, files, native) => {
    expect(decide("pull_request", files)).toEqual({ native, release: false });
  });

  it("모르는 이벤트는 건너뛰지 않고 실패한다", () => {
    expect(() => decide("", IOS_ONLY)).toThrow();
  });

  it("릴리스 경로가 워크플로의 on.push.paths 와 같다", () => {
    // 한쪽에만 경로를 더하면 빌드는 돌지만 릴리스는 조용히 빠진다
    const pushPaths = workflow.match(/\n {2}push:\n(?: {4}.*\n)*? {4}paths: (\[.*\])\n/)?.[1];
    expect(JSON.parse(pushPaths ?? "[]")).toEqual(RELEASE_PATHS);
  });
});
