import { describe, expect, it } from "vitest";
import { currentPlatform, toPlatform } from "../src/platform";

describe("toPlatform", () => {
  it.each([
    ["ios", "ios"],
    ["android", "android"],
  ])("모바일 %s 는 그대로", (os, expected) => {
    expect(toPlatform(os)).toBe(expected);
  });

  it.each(["macos", "windows", "linux"])("%s 는 데스크톱", (os) => {
    expect(toPlatform(os)).toBe("desktop");
  });

  it.each(["", "freebsd", "IOS"])("알 수 없는 값 %j 는 데스크톱(지금 동작이 안전한 기본값)", (os) => {
    expect(toPlatform(os)).toBe("desktop");
  });
});

describe("currentPlatform", () => {
  it("Tauri 밖(브라우저·jsdom)이라 플러그인 값이 없으면 데스크톱", () => {
    expect(currentPlatform()).toBe("desktop");
  });
});
