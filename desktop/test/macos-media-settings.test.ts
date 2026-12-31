import { describe, expect, it } from "vitest";
// 실행하지 않고 글자로 읽는다(Vite raw). ios-release-settings.test.ts 와 같은 방식
import conf from "../src-tauri/tauri.conf.json?raw";
import infoIosPlist from "../src-tauri/Info.ios.plist?raw";
import generatedInfoPlist from "../src-tauri/gen/apple/tadak-live-desktop_iOS/Info.plist?raw";

/**
 * macOS 앱의 카메라·마이크 선언(#184)이 iOS 앱으로 새지 않는지 본다. macOS 앱에 실제로 들어갔는지는
 * 완성된 설치 파일로 확인한다(scripts/check-macos-media.sh, CI 의 macOS 빌드).
 */
describe("카메라·마이크 선언", () => {
  it("macOS 전용 파일에 둔다", () => {
    // Tauri CLI 는 src-tauri/Info.plist 를 iOS 빌드에도 합치므로 그 이름을 쓰지 않는다
    expect(JSON.parse(conf).bundle.macOS.infoPlist).toBe("./Info.macos.plist");
    expect(Object.keys(import.meta.glob("../src-tauri/Info*.plist"))).not.toContain("../src-tauri/Info.plist");
  });

  it("시청만 하는 iOS 앱은 선언하지 않는다(SPEC-mobile-app.md 가정 8)", () => {
    for (const plist of [infoIosPlist, generatedInfoPlist]) {
      expect(plist).not.toMatch(/NS(Camera|Microphone)UsageDescription/);
    }
  });
});
