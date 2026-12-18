import { describe, expect, it } from "vitest";
// 실행하지 않고 글자로 읽는다(Vite raw). Node fs 를 쓰지 않아 tsconfig 에 Node 타입을 더하지 않아도 된다
import iosConf from "../src-tauri/tauri.ios.conf.json?raw";
import androidConf from "../src-tauri/tauri.android.conf.json?raw";
import projectYml from "../src-tauri/gen/apple/project.yml?raw";
import pbxproj from "../src-tauri/gen/apple/tadak-live-desktop.xcodeproj/project.pbxproj?raw";

/**
 * 모바일 번들 ID 가 손으로 복사된 네 파일에서 같은지, 팀 ID 가 저장소에 다시 들어오지 않았는지 본다.
 *
 * 번들 ID 는 App Store Connect 에 앱을 만들면 바꿀 수 없고, 스펙(SPEC-mobile-app.md 결정 3)은 iOS·Android 에
 * 하나의 식별자를 쓴다. gen/apple 은 `ios init` 으로 다시 만들지 않고 값만 고치므로(손으로 고친 곳이 있을 수 있어서)
 * 한 곳만 바뀌는 실수를 이 테스트가 잡는다.
 */
const EXPECTED = "im.zoek.tadaklive";

/** 문자열에서 정규식의 첫 번째 묶음을 모두 모은다. */
function all(text: string, pattern: RegExp): string[] {
  return [...text.matchAll(pattern)].map((m) => m[1]);
}

describe("모바일 번들 ID", () => {
  it("Tauri iOS·Android 설정이 같은 식별자를 쓴다", () => {
    expect(JSON.parse(iosConf).identifier).toBe(EXPECTED);
    expect(JSON.parse(androidConf).identifier).toBe(EXPECTED);
  });

  it("Xcode 프로젝트(project.yml, project.pbxproj)도 같은 번들 ID 를 쓴다", () => {
    expect(all(projectYml, /PRODUCT_BUNDLE_IDENTIFIER:\s*(\S+)/g)).toEqual([EXPECTED]);
    // debug·release 두 빌드 설정에 하나씩 있다
    expect(all(pbxproj, /PRODUCT_BUNDLE_IDENTIFIER = ([^;]+);/g)).toEqual([EXPECTED, EXPECTED]);
  });

  it("project.pbxproj 에 팀 ID 가 커밋돼 있지 않다", () => {
    // Tauri 가 빌드할 때 APPLE_DEVELOPMENT_TEAM 값을 여기에 적을 수 있다. 팀 ID 는 환경변수로만 넣는다(SPEC-ios-release.md 가정 2).
    // 개인 팀 ID 가 남아 있으면 그 팀으로 서명돼 번들 ID 가 엉뚱한 팀에 잡힐 수 있다(#86에서 실제로 일어남)
    expect(pbxproj).not.toMatch(/DEVELOPMENT_TEAM = "?[A-Z0-9]+"?;/);
  });
});
