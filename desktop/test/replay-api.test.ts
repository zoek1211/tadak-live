import { describe, expect, it, vi } from "vitest";
import { createReplayApi, failureText, ReplayError } from "../src/replay-api";

const comment = { id: 3, authorNickname: "나", body: "안녕", createdAt: "2027-01-01T00:00:00Z", updatedAt: null, mine: true };

describe("다시 보기 API", () => {
  it("명령마다 Rust 가 받는 이름으로 값을 넘긴다", async () => {
    const call = vi.fn(async (_command: string, _args?: unknown): Promise<unknown> => null);
    const api = createReplayApi(call);
    await api.writeComment(2, "글");
    await api.editComment(3, "고침");
    await api.deleteComment(3);
    await api.report("COMMENT", 3, "SPAM", "설명");
    await api.block("COMMENT_AUTHOR", 3);
    expect(call.mock.calls).toEqual([
      ["write_comment", { id: 2, body: "글" }],
      ["edit_comment", { id: 3, body: "고침" }],
      ["delete_comment", { id: 3 }],
      ["report_content", { target: "COMMENT", id: 3, reason: "SPAM", description: "설명" }],
      ["block_member", { target: "COMMENT_AUTHOR", id: 3 }],
    ]);
  });

  it("로그인했는지 모르는(null) 답도 댓글 목록으로 받는다", async () => {
    const page = { loggedIn: null, comments: [comment] };
    await expect(createReplayApi(vi.fn(async () => page) as never).comments(1)).resolves.toEqual(page);
  });

  it("댓글 목록과 저장한 제목을 돌려주고, 모양이 다르면 실패로 본다", async () => {
    const page = { loggedIn: true, comments: [comment] };
    expect(await createReplayApi(async () => page).comments(2)).toEqual(page);
    expect(await createReplayApi(async () => ({ title: "새 제목" })).rename(2, " 새 제목")).toBe("새 제목");
    for (const wrong of [null, {}, { loggedIn: true, comments: [{ ...comment, body: 1 }] }]) {
      await expect(createReplayApi(async () => wrong).comments(2)).rejects.toMatchObject({ kind: "failed" });
    }
    await expect(createReplayApi(async () => null).rename(2, "제목")).rejects.toMatchObject({ kind: "failed" });
  });

  it("서버의 이유는 그대로, 처리됐는지 모르면 확인하라고 알린다", async () => {
    const fail = (reason: unknown) => createReplayApi(async () => Promise.reject(reason)).writeComment(2, "글").catch((e: unknown) => e);
    const text = async (reason: unknown) => failureText(await fail(reason), "모름");
    expect(await text({ kind: "rejected", message: "쓸 수 없는 말이에요." })).toBe("쓸 수 없는 말이에요.");
    expect(await text({ kind: "login", message: "서버가 401 로 답했습니다" })).toContain("로그인이 필요해요");
    expect(await text({ kind: "gone", message: "" })).toContain("이미 지워졌어요");
    expect(await text({ kind: "failed", message: "error sending request" })).toBe("모름");
    expect(await text({ kind: "처음 보는 값", message: "x" })).toBe("모름");
    expect(await text("명령이 없습니다")).toBe("모름");
    expect(await fail("x")).toBeInstanceOf(ReplayError);
  });
});
