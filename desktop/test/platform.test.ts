import { describe, expect, it, vi } from "vitest";
import { applyAppUserAgent, currentPlatform, toPlatform } from "../src/platform";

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

describe("applyAppUserAgent", () => {
  const UA = "Mozilla/5.0 (iPhone) AppleWebKit/605.1.15";

  it.each(["ios", "android"] as const)("%s 에서는 기본 UA 를 넘겨 명령을 한 번 부른다", async (platform) => {
    const call = vi.fn().mockResolvedValue(undefined);
    await applyAppUserAgent(platform, UA, call);
    expect(call).toHaveBeenCalledTimes(1);
    expect(call).toHaveBeenCalledWith("set_app_user_agent", { baseUserAgent: UA });
  });

  it("데스크톱(브라우저 포함)에서는 명령을 부르지 않는다", async () => {
    const call = vi.fn();
    await applyAppUserAgent("desktop", UA, call);
    expect(call).not.toHaveBeenCalled();
  });

  it("명령이 실패하면 그 오류를 돌려준다(부르는 쪽이 정한다)", async () => {
    const call = vi.fn().mockRejectedValue("User-Agent 에 제어문자가 있습니다");
    await expect(applyAppUserAgent("ios", UA, call)).rejects.toBe("User-Agent 에 제어문자가 있습니다");
  });
});
