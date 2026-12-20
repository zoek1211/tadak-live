import { describe, expect, it } from "vitest";
// 실행하지 않고 글자로 읽는다(Vite raw). mobile-identifier.test.ts 와 같은 방식
import iosConf from "../src-tauri/tauri.ios.conf.json?raw";
import infoIosPlist from "../src-tauri/Info.ios.plist?raw";

/**
 * App Store 업로드에 필요한 iOS 설정이 저장소에 들어 있는지 본다(SPEC-ios-release.md 가정 7, #87).
 *
 * 버전·빌드 번호가 빠지면 데스크톱 버전(0.1.0)이 그대로 올라가고, 암호화 값이 빠지면 업로드마다
 * App Store Connect 가 수출 규정을 물어 답할 때까지 테스터에게 배포되지 않는다.
 */
describe("iOS 출시 설정", () => {
  const conf = JSON.parse(iosConf);

  it("iOS 앱 버전은 1.0.0 이다", () => {
    expect(conf.version).toBe("1.0.0");
  });

  it("빌드 번호는 1 이상의 정수 문자열이다", () => {
    // App Store Connect 는 같은 버전 안에서 빌드 번호가 겹치는 업로드를 거절한다. 업로드할 때마다 손으로 올린다
    expect(conf.bundle.iOS.bundleVersion).toMatch(/^[1-9][0-9]*$/);
  });

  it("Info.ios.plist 가 비면제 암호화를 쓰지 않는다고 밝힌다", () => {
    // <key> 바로 다음 값이 <false/> 인지 본다. 키만 있고 값이 true 면 업로드마다 수출 서류를 요구받는다
    expect(infoIosPlist).toMatch(/<key>ITSAppUsesNonExemptEncryption<\/key>\s*<false\/>/);
  });
});
