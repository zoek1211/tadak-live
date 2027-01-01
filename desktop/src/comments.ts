/** 다시 보기 화면의 댓글(불가의 이야기): 읽기, 쓰기, 내 댓글 고치기·지우기, 남의 댓글 신고·차단. */
import { el } from "./dom";
import { formatTime, timeElement } from "./format";
import { type ActionArea, actionArea, blockPanel, button, deletePanel, editPanel, loginPanel, reportPanel } from "./panels";
import { type Comment, type CommentPage, failureText, type ReplayApi } from "./replay-api";

/** 댓글의 최대 길이(서버의 Comment.MAX_BODY_LENGTH). */
const MAX_LENGTH = 500;

/** 댓글이 화면 밖과 주고받는 일. */
export interface CommentHandlers {
  onLogin(): void;
  /** 잠깐 떠 있는 안내를 띄운다. */
  notify(message: string): void;
}

/** 그려 둔 댓글 영역. */
export interface CommentSection {
  node: HTMLElement;
  /** 댓글을 다시 받는다. 받지 못하면 있던 댓글을 둔다. */
  reload(): Promise<void>;
  /** 마지막으로 받은 답에서 로그인했는가. 아직 모르면 null. */
  loggedIn(): boolean | null;
}

/** 댓글 영역을 만들고 바로 받기 시작한다. */
export function commentSection(broadcastId: number, api: ReplayApi, h: CommentHandlers): CommentSection {
  const count = el("span", { className: "comment-count", text: "0", attrs: { hidden: "" } });
  const list = el("ul", { className: "comment-list" });
  const status = el("div", { className: "comment-status", attrs: { role: "status" } }, [el("p", { text: "이야기를 불러오는 중이에요…" })]);
  const write = el("div");
  const node = el("section", { className: "comments", attrs: { "aria-label": "댓글" } }, [
    el("h2", { text: "불가의 이야기 " }, [count]),
    list,
    status,
    write,
  ]);

  let page: CommentPage | null = null;
  // 가장 최근 요청의 번호. 먼저 보낸 요청의 답이 늦게 와서 방금 쓴 댓글을 지우지 않게, 옛 답은 버린다
  let latest = 0;

  const reload = async (): Promise<void> => {
    const mine = ++latest;
    try {
      const answer = await api.comments(broadcastId);
      if (mine !== latest) return;
      draw(answer);
    } catch (e) {
      // 이미 보이는 댓글을 잠깐의 오류로 지우지 않는다
      if (mine !== latest || page) return;
      status.replaceChildren(
        el("p", { text: failureText(e, "이야기를 불러오지 못했어요.") }),
        button("다시 불러오기", "button button-secondary button-small", () => void reload()),
      );
    }
  };

  const draw = (next: CommentPage): void => {
    if (page?.loggedIn !== next.loggedIn) drawWrite(next.loggedIn);
    page = next;
    count.textContent = String(next.comments.length);
    count.hidden = false;
    status.replaceChildren(...(next.comments.length ? [] : [el("p", { text: "아직 이야기가 없어요. 첫마디를 건네 보세요." })]));
    // 고치거나 신고 내용을 적는 중인 댓글은 그대로 옮겨 쓴다: 다른 앱에 다녀오기만 해도(다시 받음) 적던 글이 사라지지 않게
    const open = new Map(
      [...list.children].filter((li) => li.querySelector(".panel")).map((li) => [(li as HTMLElement).dataset.commentId, li]),
    );
    list.replaceChildren(...next.comments.map((c) => open.get(String(c.id)) ?? commentItem(c)));
  };

  /** 이 댓글의 칸을 닫고 새로 받는다. 칸을 먼저 닫아야 draw 가 옛 모습을 남기지 않는다. */
  const finish = (area: ActionArea, message?: string): void => {
    area.close();
    if (message) h.notify(message);
    void reload();
  };

  /** 로그인해야 하는 칸이면 먼저 로그인을 안내한다. */
  const needsLogin = (area: ActionArea, panel: () => HTMLElement): HTMLElement =>
    page?.loggedIn ? panel() : loginPanel(h.onLogin, area.close);

  const commentItem = (c: Comment): HTMLElement => {
    const small = "button button-secondary button-small";
    const actions = c.mine
      ? actionArea([
          {
            text: "고치기", className: small,
            panel: (area) =>
              editPanel({ label: "댓글 고치기", value: c.body, maxLength: MAX_LENGTH, multiline: true }, async (body) => {
                await api.editComment(c.id, body);
                finish(area, "댓글을 고쳤어요.");
              }, area.close),
          },
          {
            text: "지우기", className: small,
            panel: (area) =>
              deletePanel("이 댓글을 지울까요? 되돌릴 수 없어요.", "지웠는지 확인하지 못했어요. 인터넷 연결을 확인하고 다시 해 주세요.", async () => {
                await api.deleteComment(c.id);
                finish(area, "댓글을 지웠어요.");
              }, area.close),
          },
        ])
      : actionArea([
          {
            text: "신고", className: small,
            panel: (area) => needsLogin(area, () =>
              reportPanel(api, "COMMENT", c.id, c.body, () => finish(area, "신고를 받았어요."), area.close)),
          },
          {
            text: "작성자 신고", className: small,
            panel: (area) => needsLogin(area, () =>
              reportPanel(api, "COMMENT_AUTHOR", c.id, c.authorNickname, () => finish(area, "신고를 받았어요."), area.close)),
          },
          {
            text: "작성자 차단", className: small,
            panel: (area) => needsLogin(area, () =>
              blockPanel(c.authorNickname, async () => {
                await api.block("COMMENT_AUTHOR", c.id);
                finish(area, "차단했어요.");
              }, area.close)),
          },
        ]);
    const time = timeElement(c.createdAt);
    if (c.updatedAt) time.textContent += ` (수정됨 · ${formatTime(c.updatedAt).slice(-5)})`; // 웹과 같이 시:분만
    return el("li", { className: c.mine ? "comment comment-mine" : "comment", attrs: { "data-comment-id": String(c.id) } }, [
      el("strong", { className: "comment-author", text: c.authorNickname }),
      time,
      el("p", { className: "comment-body", text: c.body }),
      actions.node,
    ]);
  };

  const drawWrite = (loggedIn: boolean): void => {
    if (!loggedIn) {
      write.replaceChildren(button("로그인하고 이야기 보태기", "button button-secondary", h.onLogin));
      return;
    }
    const body = el("textarea", { attrs: { rows: "2", maxlength: String(MAX_LENGTH), required: "", placeholder: "불가에 한마디" } });
    const send = el("button", { className: "button", text: "보내기", attrs: { type: "submit" } });
    const error = el("p", { className: "panel-error", attrs: { role: "alert" } });
    const form = el("form", { className: "comment-form" }, [el("label", { text: "이야기 보태기" }, [body]), error, send]);
    form.addEventListener("submit", (e) => {
      e.preventDefault(); // 폼을 실제로 보내면 앱 화면이 새로 열린다
      if (send.disabled) return;
      send.disabled = true;
      error.textContent = "";
      api.writeComment(broadcastId, body.value)
        .then(() => {
          body.value = "";
        })
        .catch((reason: unknown) => {
          // 답만 못 받고 올라갔을 수 있다. 아래에서 목록을 새로 받으므로 두 번 올리기 전에 볼 수 있다
          error.textContent = failureText(reason, "올렸는지 확인하지 못했어요. 위에 보이지 않으면 다시 보내 주세요.");
        })
        .finally(() => {
          send.disabled = false;
          void reload();
        });
    });
    write.replaceChildren(form);
  };

  void reload();
  return { node, reload, loggedIn: () => page?.loggedIn ?? null };
}
