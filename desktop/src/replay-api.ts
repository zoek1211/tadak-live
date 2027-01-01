/**
 * 다시 보기 화면의 서버 일: 댓글 읽기·쓰기, 제목 수정, 신고, 차단. 앱 화면은 서버와 다른 출처라 로그인 쿠키를 싣지 못해
 * Rust 명령(replay.rs)이 대신 부른다. 계약: SPEC-broadcast-api.md
 */
import { invoke } from "@tauri-apps/api/core";
import type { InvokeFn } from "./platform";
import { callWithTimeout } from "./recorded-delete";

/** 댓글 하나. */
export interface Comment {
  id: number;
  authorNickname: string;
  body: string;
  createdAt: string;
  /** 고친 적이 없으면 null. */
  updatedAt: string | null;
  /** 내가 쓴 댓글인가. */
  mine: boolean;
}

/** 댓글 목록과, 읽은 사람이 로그인했는지. */
export interface CommentPage {
  /** 로그인 쿠키를 읽지 못해 모르면 null(replay.rs). 그때는 comments 의 mine 도 믿을 수 없다. */
  loggedIn: boolean | null;
  comments: Comment[];
}

/** 신고·차단 대상의 종류(서버의 ReportRequestType 가운데 이 화면이 쓰는 것). */
export type ReportTarget = "RECORDED" | "BROADCAST_OWNER" | "COMMENT" | "COMMENT_AUTHOR";

/** 신고 사유. 서버의 ReportReason 과 이름·글자·순서가 같아야 한다(서버의 AppReplayApiTest 가 이 파일을 읽어 비교한다). */
export const REPORT_REASONS: readonly (readonly [name: string, label: string])[] = [
  ["SPAM", "스팸·광고"],
  ["HATE", "혐오·괴롭힘"],
  ["SEXUAL", "성적인 콘텐츠"],
  ["VIOLENCE", "폭력·위험"],
  ["OTHER", "기타"],
];

/** 실패의 종류(replay.rs 의 ErrorKind). failed 는 처리됐는지조차 모르는 경우를 포함한다. */
export type FailureKind = "rejected" | "login" | "forbidden" | "gone" | "failed";

/** 서버 일이 실패함. message 는 rejected 일 때만 회원에게 그대로 보일 이유다. */
export class ReplayError extends Error {
  constructor(
    readonly kind: FailureKind,
    message: string,
  ) {
    super(message);
    this.name = "ReplayError";
  }
}

const KINDS: readonly string[] = ["rejected", "login", "forbidden", "gone", "failed"];

/** 실패를 회원에게 보일 말로 바꾼다. unsure 는 처리됐는지 모를 때의 안내다. */
export function failureText(error: unknown, unsure: string): string {
  if (!(error instanceof ReplayError)) return unsure;
  switch (error.kind) {
    case "rejected":
      return error.message;
    case "login":
      return "로그인이 필요해요. 로그인한 뒤 다시 해 주세요.";
    case "forbidden":
      return "내가 올린 것만 바꿀 수 있어요.";
    case "gone":
      return "이미 지워졌어요.";
    case "failed":
      return unsure;
  }
}

/** 다시 보기 화면이 부르는 일. 모두 실패하면 ReplayError 를 던진다. */
export interface ReplayApi {
  comments(broadcastId: number): Promise<CommentPage>;
  writeComment(broadcastId: number, body: string): Promise<void>;
  editComment(commentId: number, body: string): Promise<void>;
  deleteComment(commentId: number): Promise<void>;
  /** 서버가 저장한 제목(앞뒤 공백을 다듬은 것)을 돌려준다. */
  rename(broadcastId: number, title: string): Promise<string>;
  report(target: ReportTarget, id: number, reason: string, description: string): Promise<void>;
  block(target: ReportTarget, id: number): Promise<void>;
}

function isComment(value: unknown): value is Comment {
  const c = value as Comment | null;
  return (
    typeof c === "object" && c !== null && typeof c.id === "number" && typeof c.authorNickname === "string" &&
    typeof c.body === "string" && typeof c.createdAt === "string" && typeof c.mine === "boolean" &&
    (c.updatedAt === null || typeof c.updatedAt === "string")
  );
}

/** Rust 명령을 부르는 실제 구현. call 은 테스트가 가짜로 바꿔 끼운다. */
export function createReplayApi(call: InvokeFn = invoke): ReplayApi {
  const run = async (command: string, args: Record<string, unknown>): Promise<unknown> => {
    try {
      return await callWithTimeout(call, command, args);
    } catch (e) {
      // Rust 의 CallError 는 평범한 객체로 온다. 그 밖(시간 제한, 앱 밖에서 실행)은 모두 failed 다
      const { kind, message } = (typeof e === "object" && e !== null ? e : {}) as { kind?: unknown; message?: unknown };
      const known = typeof kind === "string" && KINDS.includes(kind);
      throw new ReplayError(known ? (kind as FailureKind) : "failed", typeof message === "string" ? message : String(e));
    }
  };
  return {
    async comments(id) {
      const page = (await run("load_comments", { id })) as CommentPage | null;
      if (!page || (page.loggedIn !== null && typeof page.loggedIn !== "boolean") || !Array.isArray(page.comments) || !page.comments.every(isComment)) {
        throw new ReplayError("failed", "댓글 목록의 모양이 다릅니다");
      }
      return page;
    },
    async writeComment(id, body) {
      await run("write_comment", { id, body });
    },
    async editComment(id, body) {
      await run("edit_comment", { id, body });
    },
    async deleteComment(id) {
      await run("delete_comment", { id });
    },
    async rename(id, title) {
      const saved = (await run("rename_recorded", { id, title })) as { title?: unknown } | null;
      if (typeof saved?.title !== "string") throw new ReplayError("failed", "저장한 제목이 오지 않았습니다");
      return saved.title;
    },
    async report(target, id, reason, description) {
      await run("report_content", { target, id, reason, description });
    },
    async block(target, id) {
      await run("block_member", { target, id });
    },
  };
}
