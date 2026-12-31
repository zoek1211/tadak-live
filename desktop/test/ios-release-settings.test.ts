import { describe, expect, it } from "vitest";
// 실행하지 않고 글자로 읽는다(Vite raw). mobile-identifier.test.ts 와 같은 방식
import iosConf from "../src-tauri/tauri.ios.conf.json?raw";
import infoIosPlist from "../src-tauri/Info.ios.plist?raw";
// tauri ios build 가 만들어 커밋해 둔 Xcode 쪽 Info.plist. Xcode 에서 바로 Archive 하면 이 값이 그대로 들어간다
import generatedInfoPlist from "../src-tauri/gen/apple/tadak-live-desktop_iOS/Info.plist?raw";
import projectYml from "../src-tauri/gen/apple/project.yml?raw";
import pbxproj from "../src-tauri/gen/apple/tadak-live-desktop.xcodeproj/project.pbxproj?raw";

/** plist 글자에서 <key>key</key> 바로 다음 <string> 값을 꺼낸다. 없으면 undefined */
function plistString(plist: string, key: string): string | undefined {
  return plist.match(new RegExp(`<key>${key}</key>\\s*<string>([^<]*)</string>`))?.[1];
}

/**
 * App Store 업로드에 필요한 iOS 설정이 저장소에 들어 있는지 본다(SPEC-ios-release.md 가정 7, #87).
 *
 * 버전·빌드 번호가 빠지면 데스크톱 버전(0.1.0)이 그대로 올라가고, 암호화 값이 빠지면 업로드마다
 * App Store Connect 가 수출 규정을 물어 답할 때까지 테스터에게 배포되지 않는다.
 */
describe("iOS 출시 설정", () => {
  const conf = JSON.parse(iosConf);

  it("iOS 앱 버전이 따로 있고 App Store 형식(점으로 나눈 정수 세 개 이하)이다", () => {
    // 구체적인 값(1.0.0)은 스펙 가정 4가 정한다. 여기서는 빠졌거나(빠지면 데스크톱 버전이 그대로 올라감) 형식이 틀린 것만 막아,
    // 버전을 올려도 깨지지 않게 한다. 데스크톱 버전과 다르다는 검사는 두지 않는다: 둘이 우연히 같아질 수 있다
    expect(conf.version).toMatch(/^[0-9]+(\.[0-9]+){0,2}$/);
  });

  it("빌드 번호는 1 이상의 정수 문자열이다", () => {
    // App Store Connect 는 같은 버전 안에서 빌드 번호가 겹치는 업로드를 거절한다. 업로드할 때마다 손으로 올린다
    expect(conf.bundle.iOS.bundleVersion).toMatch(/^[1-9][0-9]*$/);
  });

  it("커밋된 생성 Info.plist 의 버전·빌드 번호가 tauri.ios.conf.json 과 같다", () => {
    // 빌드는 tauri.ios.conf.json 값으로 생성 파일을 덮어쓴다. 둘이 어긋난 채 커밋되면 로컬 빌드마다 파일이 바뀌고,
    // Xcode 에서 바로 Archive 했을 때 이미 쓴 번호가 들어가 업로드가 거절된다. 번호를 올릴 때 둘을 함께 바꾼다
    expect(plistString(generatedInfoPlist, "CFBundleShortVersionString")).toBe(conf.version);
    expect(plistString(generatedInfoPlist, "CFBundleVersion")).toBe(conf.bundle.iOS.bundleVersion);
  });

  it("iPhone 전용이다", () => {
    // iPad 를 지원해 한 번 출시하면 다음 버전에서 뺄 수 없고 iPad 스크린샷도 내야 한다. 1 = iPhone, 2 = iPad
    expect(projectYml).toMatch(/TARGETED_DEVICE_FAMILY: "1"/);
    const families = [...pbxproj.matchAll(/TARGETED_DEVICE_FAMILY = ([^;]+);/g)].map((m) => m[1]);
    expect(families).toEqual(["1", "1"]); // debug 와 release
  });

  it("Info.ios.plist 가 비면제 암호화를 쓰지 않는다고 밝힌다", () => {
    // <key> 바로 다음 값이 <false/> 인지 본다. 키만 있고 값이 true 면 업로드마다 수출 서류를 요구받는다
    expect(infoIosPlist).toMatch(/<key>ITSAppUsesNonExemptEncryption<\/key>\s*<false\/>/);
  });
});
