import { describe, expect, it } from "vitest";
import { formatTime, machineTime } from "../src/format";

describe("formatTime", () => {
  it("UTC 시각을 서울 시각 yyyy-MM-dd HH:mm 으로(웹과 같은 형식)", () => {
    expect(formatTime("2026-11-22T01:03:00Z")).toBe("2026-11-22 10:03");
    expect(formatTime("2026-11-20T15:30:00.123456Z")).toBe("2026-11-21 00:30");
  });
});

describe("machineTime", () => {
  it("datetime 속성용 ISO(UTC, 밀리초 세 자리)로 바꾼다. HTML 은 소수점 아래 세 자리까지만 허용한다", () => {
    expect(machineTime("2026-11-22T01:03:00Z")).toBe("2026-11-22T01:03:00.000Z");
    expect(machineTime("2026-11-20T15:30:00.123456Z")).toBe("2026-11-20T15:30:00.123Z");
  });

  it("날짜로 읽을 수 없는 값이면 예외 대신 받은 글자를 그대로 돌려준다", () => {
    expect(machineTime("not-a-date")).toBe("not-a-date");
  });
});
