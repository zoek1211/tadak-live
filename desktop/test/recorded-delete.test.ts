import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { LOGIN_CHECK_TIMEOUT_MS } from "../src/login-state";
import { deleteRecorded, ownsRecorded } from "../src/recorded-delete";

/** 명령이 끝내 답하지 않는 경우(#202): 화면이 "지우는 중…"에서 잠긴 채 남지 않아야 한다. */
const never = () => new Promise<unknown>(() => {});

beforeEach(() => void vi.useFakeTimers());
afterEach(() => void vi.useRealTimers());

it("내 영상인지 답이 없으면 시간이 지나 모름이 된다", async () => {
  const answer = ownsRecorded(2, never);
  await vi.advanceTimersByTimeAsync(LOGIN_CHECK_TIMEOUT_MS);
  await expect(answer).resolves.toBe("unknown");
});

it("삭제의 답이 없으면 시간이 지나 실패한다", async () => {
  const failed = expect(deleteRecorded(2, never)).rejects.toThrow("delete_recorded");
  await vi.advanceTimersByTimeAsync(LOGIN_CHECK_TIMEOUT_MS);
  await failed;
});
