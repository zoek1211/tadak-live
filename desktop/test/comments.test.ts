import { afterEach, expect, it, vi } from "vitest";
import { commentSection } from "../src/comments";
import { type Comment, type CommentPage, ReplayError } from "../src/replay-api";
import { fakeReplayApi } from "./fixtures";

const comment = (over: Partial<Comment>): Comment => ({
  id: 1, authorNickname: "손님", body: "안녕", createdAt: "2027-01-01T00:00:00Z", updatedAt: null, mine: false, ...over,
});
const mine = comment({ id: 2, authorNickname: "나", body: "내 말", mine: true });

const buttons = (text: string) => [...document.querySelectorAll("button")].filter((b) => b.textContent === text);
const textarea = (selector: string) => document.querySelector<HTMLTextAreaElement>(`${selector} textarea`)!;

/** 댓글 영역을 화면에 붙이고 처음 받은 댓글이 그려질 때까지 기다린다. */
async function open(page: CommentPage) {
  const api = fakeReplayApi();
  api.comments.mockResolvedValue(page);
  const h = { onLogin: vi.fn(), notify: vi.fn() };
  const section = commentSection(7, api, h);
  document.body.replaceChildren(section.node);
  await vi.waitFor(() => expect(section.loggedIn()).not.toBeNull());
  return { api, h, section };
}

afterEach(() => document.body.replaceChildren());

it("내 댓글에는 고치기·지우기, 남의 댓글에는 신고·차단이 있고 글은 글자로만 넣는다", async () => {
  await open({ loggedIn: true, comments: [comment({ body: "<b>굵게</b>" }), mine] });
  const [other, own] = [...document.querySelectorAll("li.comment")];
  const names = (li: Element) => [...li.querySelectorAll("button")].map((b) => b.textContent);
  expect(names(other)).toEqual(["신고", "작성자 신고", "작성자 차단"]);
  expect(names(own)).toEqual(["고치기", "지우기"]);
  expect(other.querySelector(".comment-body")!.textContent).toBe("<b>굵게</b>");
  expect(document.querySelector(".comment-count")!.textContent).toBe("2");
});

it("보내면 입력 칸을 비우고 목록을 새로 받는다", async () => {
  const { api } = await open({ loggedIn: true, comments: [] });
  expect(document.body.textContent).toContain("아직 이야기가 없어요");
  textarea(".comment-form").value = "새 글";
  api.comments.mockResolvedValue({ loggedIn: true, comments: [mine] });
  buttons("보내기")[0].click();
  buttons("보내기")[0].click(); // 답을 기다리는 동안 두 번 눌러도 한 번만 간다
  await vi.waitFor(() => expect(document.querySelectorAll("li.comment")).toHaveLength(1));
  expect(api.writeComment).toHaveBeenCalledExactlyOnceWith(7, "새 글");
  expect(textarea(".comment-form").value).toBe("");
});

it("거절되면 이유를 보이고 적은 글을 남긴다", async () => {
  const { api } = await open({ loggedIn: true, comments: [] });
  api.writeComment.mockRejectedValue(new ReplayError("rejected", "쓸 수 없는 말이 있어요."));
  textarea(".comment-form").value = "나쁜 말";
  buttons("보내기")[0].click();
  await vi.waitFor(() => expect(document.querySelector(".comment-form [role=alert]")!.textContent).toBe("쓸 수 없는 말이 있어요."));
  expect(textarea(".comment-form").value).toBe("나쁜 말");
});

it("내 댓글을 고치고 지운다", async () => {
  const { api } = await open({ loggedIn: true, comments: [mine] });
  buttons("고치기")[0].click();
  expect(textarea("li").value).toBe("내 말");
  textarea("li").value = "고친 말";
  api.comments.mockResolvedValue({ loggedIn: true, comments: [{ ...mine, body: "고친 말", updatedAt: "2027-01-01T01:02:00Z" }] });
  buttons("저장")[0].click();
  await vi.waitFor(() => expect(document.querySelector(".comment-body")!.textContent).toBe("고친 말"));
  expect(api.editComment).toHaveBeenCalledWith(2, "고친 말");
  expect(document.querySelector("li time")!.textContent).toContain("수정됨 · 10:02"); // 서울 시간

  buttons("지우기")[0].click();
  expect(api.deleteComment).not.toHaveBeenCalled(); // 먼저 묻는다
  api.comments.mockResolvedValue({ loggedIn: true, comments: [] });
  buttons("지우기")[0].click();
  await vi.waitFor(() => expect(document.querySelector("li.comment")).toBeNull());
  expect(api.deleteComment).toHaveBeenCalledWith(2);
});

it("작성자를 차단하면 새로 받아 댓글이 사라진다", async () => {
  const { api, h } = await open({ loggedIn: true, comments: [comment({})] });
  buttons("작성자 차단")[0].click();
  api.comments.mockResolvedValue({ loggedIn: true, comments: [] });
  buttons("차단하기")[0].click();
  await vi.waitFor(() => expect(document.querySelector("li.comment")).toBeNull());
  expect(api.block).toHaveBeenCalledWith("COMMENT_AUTHOR", 1);
  expect(h.notify).toHaveBeenCalledWith("차단했어요.");
});

it("비로그인이면 입력 칸과 신고 칸 대신 로그인을 안내한다", async () => {
  const { h } = await open({ loggedIn: false, comments: [comment({})] });
  expect(document.querySelector(".comment-form")).toBeNull();
  buttons("신고")[0].click();
  expect(buttons("신고하기")).toHaveLength(0);
  buttons("로그인")[0].click();
  buttons("로그인하고 이야기 보태기")[0].click();
  expect(h.onLogin).toHaveBeenCalledTimes(2);
});

it("다시 받아도 적던 글과 펼친 칸은 그대로다", async () => {
  const { api, section } = await open({ loggedIn: true, comments: [mine] });
  textarea(".comment-form").value = "쓰던 글";
  buttons("고치기")[0].click();
  textarea("li").value = "고치던 글";
  api.comments.mockResolvedValue({ loggedIn: true, comments: [mine, comment({ id: 9 })] });
  await section.reload();
  expect(document.querySelectorAll("li.comment")).toHaveLength(2);
  expect(textarea("li").value).toBe("고치던 글");
  expect(textarea(".comment-form").value).toBe("쓰던 글");
});

it("처음부터 못 받으면 다시 불러오기를 두고, 받은 뒤의 실패는 있던 댓글을 지우지 않는다", async () => {
  const api = fakeReplayApi();
  api.comments.mockRejectedValueOnce(new ReplayError("failed", "offline")).mockResolvedValue({ loggedIn: true, comments: [mine] });
  const section = commentSection(7, api, { onLogin: vi.fn(), notify: vi.fn() });
  document.body.replaceChildren(section.node);
  await vi.waitFor(() => expect(buttons("다시 불러오기")).toHaveLength(1));
  buttons("다시 불러오기")[0].click();
  await vi.waitFor(() => expect(document.querySelectorAll("li.comment")).toHaveLength(1));

  api.comments.mockRejectedValue(new ReplayError("failed", "offline"));
  await section.reload();
  expect(document.querySelectorAll("li.comment")).toHaveLength(1);
});

it("먼저 보낸 요청의 늦은 답이 새 목록을 덮지 않는다", async () => {
  const { api, section } = await open({ loggedIn: true, comments: [] });
  let answerOld!: (page: CommentPage) => void;
  api.comments.mockReturnValueOnce(new Promise((resolve) => (answerOld = resolve)));
  const old = section.reload();
  api.comments.mockResolvedValue({ loggedIn: true, comments: [mine] });
  await section.reload();
  answerOld({ loggedIn: true, comments: [] });
  await old;
  expect(document.querySelectorAll("li.comment")).toHaveLength(1);
});

it("로그인했는지 한 번 확인하지 못해도 쓰던 글과 내 댓글의 버튼을 그대로 둔다", async () => {
  const { api, section } = await open({ loggedIn: true, comments: [mine] });
  textarea(".comment-form").value = "쓰던 글";
  // 쿠키를 못 읽으면 서버는 내 댓글을 알아보지 못한다(replay.rs 가 loggedIn 을 null 로 바꾼다)
  api.comments.mockResolvedValue({ loggedIn: null, comments: [{ ...mine, mine: false }] });
  expect(await section.reload()).toBe(false);
  expect(textarea(".comment-form").value).toBe("쓰던 글");
  expect(buttons("고치기")).toHaveLength(1);
  expect(section.loggedIn()).toBe(true);
});

it("처음부터 로그인했는지 모르면 댓글만 보이고 다시 확인하게 한다", async () => {
  const api = fakeReplayApi();
  api.comments.mockResolvedValueOnce({ loggedIn: null, comments: [{ ...mine, mine: false }] });
  api.comments.mockResolvedValue({ loggedIn: true, comments: [mine] });
  const section = commentSection(7, api, { onLogin: vi.fn(), notify: vi.fn() });
  document.body.replaceChildren(section.node);
  await vi.waitFor(() => expect(buttons("다시 확인하기")).toHaveLength(1));
  expect(document.querySelectorAll("li.comment")).toHaveLength(1);
  expect(buttons("신고")).toHaveLength(0); // 내 댓글일 수도 있다
  buttons("다시 확인하기")[0].click();
  await vi.waitFor(() => expect(buttons("고치기")).toHaveLength(1));
  expect(document.querySelector(".comment-form")).not.toBeNull();
});

it("쓰는 사이 로그인이 끝나도 다시 로그인하면 쓰던 글이 있다", async () => {
  const { api, section } = await open({ loggedIn: true, comments: [] });
  textarea(".comment-form").value = "쓰던 글";
  api.comments.mockResolvedValue({ loggedIn: false, comments: [] });
  await section.reload();
  expect(buttons("로그인하고 이야기 보태기")).toHaveLength(1);
  api.comments.mockResolvedValue({ loggedIn: true, comments: [] });
  await section.reload();
  expect(textarea(".comment-form").value).toBe("쓰던 글");
});

it("올렸는데 목록을 못 받으면 올라갔다고 알리고 다시 불러오게 한다", async () => {
  const { api } = await open({ loggedIn: true, comments: [] });
  textarea(".comment-form").value = "새 글";
  api.comments.mockRejectedValue(new ReplayError("failed", "offline"));
  buttons("보내기")[0].click();
  await vi.waitFor(() => expect(buttons("다시 불러오기")).toHaveLength(1));
  expect(document.querySelector(".comment-status")!.textContent).toContain("이야기를 올렸어요");
  api.comments.mockResolvedValue({ loggedIn: true, comments: [mine] });
  buttons("다시 불러오기")[0].click();
  await vi.waitFor(() => expect(document.querySelectorAll("li.comment")).toHaveLength(1));
  expect(buttons("다시 불러오기")).toHaveLength(0);
});

it("올렸는지도 모르고 목록도 못 받으면 옛 목록을 보고 다시 보내라고 하지 않는다", async () => {
  const { api } = await open({ loggedIn: true, comments: [] });
  textarea(".comment-form").value = "새 글";
  api.writeComment.mockRejectedValue(new ReplayError("failed", "timeout"));
  api.comments.mockRejectedValue(new ReplayError("failed", "offline"));
  buttons("보내기")[0].click();
  await vi.waitFor(() => expect(buttons("다시 불러오기")).toHaveLength(1));
  const alert = () => document.querySelector(".comment-form [role=alert]")!.textContent;
  await vi.waitFor(() => expect(alert()).toContain("목록을 다시 불러와"));
  expect(alert()).not.toContain("위에 보이지 않으면");
  expect(textarea(".comment-form").value).toBe("새 글");
});

it("보내는 동안은 글을 더 적을 수 없어, 이어 적은 글이 지워지지 않는다", async () => {
  const { api } = await open({ loggedIn: true, comments: [] });
  let sent!: () => void;
  api.writeComment.mockReturnValue(new Promise((resolve) => (sent = resolve)));
  textarea(".comment-form").value = "새 글";
  buttons("보내기")[0].click();
  expect(textarea(".comment-form").readOnly).toBe(true);
  sent();
  await vi.waitFor(() => expect(textarea(".comment-form").readOnly).toBe(false));
  expect(textarea(".comment-form").value).toBe("");
});

it("로그인하고 돌아오면 로그인 안내 칸을 닫고 버튼을 새로 그린다", async () => {
  const { api, section } = await open({ loggedIn: false, comments: [{ ...mine, mine: false }] });
  buttons("신고")[0].click();
  expect(document.querySelectorAll(".login-panel")).toHaveLength(1);
  api.comments.mockResolvedValue({ loggedIn: true, comments: [mine] });
  await section.reload();
  expect(document.querySelectorAll(".login-panel")).toHaveLength(0);
  expect(buttons("고치기")).toHaveLength(1);
});

it("로그인이 끝나 올리지 못하면 화면에 알리고, 다시 로그인한 폼에는 옛 안내가 없다", async () => {
  const { api, h, section } = await open({ loggedIn: true, comments: [] });
  api.writeComment.mockRejectedValue(new ReplayError("login", "401"));
  api.comments.mockResolvedValue({ loggedIn: false, comments: [] });
  textarea(".comment-form").value = "쓰던 글";
  buttons("보내기")[0].click();
  await vi.waitFor(() => expect(h.notify).toHaveBeenCalledWith(expect.stringContaining("로그인이 필요해요")));
  api.comments.mockResolvedValue({ loggedIn: true, comments: [] });
  await section.reload();
  expect(document.querySelector(".comment-form [role=alert]")!.textContent).toBe("");
  expect(textarea(".comment-form").value).toBe("쓰던 글");
});

it("올렸는지 모른 채 로그인이 끝나면 올리지 못했다고 단정하지 않는다", async () => {
  const { api, h, section } = await open({ loggedIn: true, comments: [] });
  api.writeComment.mockRejectedValue(new ReplayError("failed", "timeout"));
  api.comments.mockResolvedValue({ loggedIn: false, comments: [] });
  textarea(".comment-form").value = "새 글";
  buttons("보내기")[0].click();
  await vi.waitFor(() => expect(h.notify).toHaveBeenCalledExactlyOnceWith(expect.stringContaining("올렸는지 확인하지 못했어요")));
  // 알림은 몇 초 뒤 사라진다. 다시 로그인해 적던 글을 또 보내기 전에 볼 수 있게 폼에도 남긴다
  api.comments.mockResolvedValue({ loggedIn: true, comments: [] });
  await section.reload();
  expect(document.querySelector(".comment-form [role=alert]")!.textContent).toContain("올렸는지 확인하지 못했어요");
});

it("로그인이 끝나도 서버가 거절한 이유를 가리지 않는다", async () => {
  const { api, h } = await open({ loggedIn: true, comments: [] });
  api.writeComment.mockRejectedValue(new ReplayError("rejected", "쓸 수 없는 말이 있어요."));
  api.comments.mockResolvedValue({ loggedIn: false, comments: [] });
  textarea(".comment-form").value = "나쁜 말";
  buttons("보내기")[0].click();
  await vi.waitFor(() => expect(h.notify).toHaveBeenCalledExactlyOnceWith("쓸 수 없는 말이 있어요."));
});

it.each([
  ["login", ""],
  ["failed", "올렸는지 확인하지 못했어요"],
] as const)("목록도 못 받은 뒤 다시 로그인하면 로그인 안내만 지운다(%s)", async (kind, left) => {
  const { api, section } = await open({ loggedIn: true, comments: [] });
  const alert = () => document.querySelector(".comment-form [role=alert]")!.textContent!;
  api.writeComment.mockRejectedValue(new ReplayError(kind, "x"));
  api.comments.mockRejectedValue(new ReplayError("failed", "offline"));
  textarea(".comment-form").value = "쓰던 글";
  buttons("보내기")[0].click();
  await vi.waitFor(() => expect(buttons("보내기")[0].disabled).toBe(false));
  expect(alert()).not.toBe("");
  api.comments.mockResolvedValue({ loggedIn: true, comments: [] });
  await section.reload();
  if (left) expect(alert()).toContain(left);
  else expect(alert()).toBe("");
});
