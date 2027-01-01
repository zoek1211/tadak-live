import { describe, expect, it } from "vitest";
import desktop from "../src-tauri/capabilities/default.json";
import mobile from "../src-tauri/capabilities/mobile.json";

/**
 * 앱 권한(capabilities)이 앱 로컬 화면에만 붙는지 본다. 앱 창은 하나(main)이고 그 창이 원격 웹 화면으로도 이동하므로(#117),
 * `remote` 항목이 생기는 순간 서버의 웹 화면이 Tauri 명령을 부를 수 있게 된다(SPEC-mobile-app.md 가정 5).
 */
describe.each([
  ["데스크톱", desktop],
  ["모바일", mobile],
])("%s 권한", (_name, capability) => {
  it("원격 웹 화면에는 권한을 주지 않는다", () => {
    expect(capability).not.toHaveProperty("remote");
    // local 을 끄면 반대로 앱 화면이 명령을 못 부른다. 적지 않으면 기본값이 켜짐이다
    expect(capability).not.toHaveProperty("local");
  });

  it("새 창을 만드는 권한이 없다: 웹 화면은 같은 창에서 연다", () => {
    expect(capability.permissions.filter((p) => p.includes("create-webview"))).toEqual([]);
  });

  it("앱 표시를 붙이는 명령을 앱 화면이 부를 수 있다", () => {
    expect(capability.permissions).toContain("allow-set-app-user-agent");
  });

  it("로그인 여부를 묻는 명령을 앱 화면이 부를 수 있다(#170)", () => {
    expect(capability.permissions).toContain("allow-check-login");
  });

  it("내 다시 보기인지 묻고 지우는 명령을 앱 화면이 부를 수 있다(#202)", () => {
    expect(capability.permissions).toEqual(expect.arrayContaining([
      "allow-owns-recorded", "allow-delete-recorded", "allow-rename-recorded",
      "allow-load-comments", "allow-write-comment", "allow-edit-comment", "allow-delete-comment",
      "allow-report-content", "allow-block-member",
    ]));
  });
});
