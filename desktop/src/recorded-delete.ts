/**
 * 내 다시 보기를 앱에서 바로 지우기(#202). 로그인 확인(login-state.ts)과 같은 까닭으로 Rust 명령(recorded_delete.rs)이
 * 웹뷰 쿠키를 실어 서버에 묻고, 여기에는 결과만 온다. 닉네임은 겹칠 수 있어 내 영상인지 가리는 데 쓰지 않는다.
 */
import { invoke } from "@tauri-apps/api/core";
import { LOGIN_CHECK_TIMEOUT_MS, type LoginCheck } from "./login-state";
import type { InvokeFn } from "./platform";

/** 명령을 부르되, 끝내 답하지 않으면 시간 제한으로 실패시킨다. Rust 쪽 제한이 같아 로그인 확인과 같은 시간을 쓴다. */
export async function callWithTimeout(call: InvokeFn, command: string, args: Record<string, unknown>): Promise<unknown> {
  let timer: ReturnType<typeof setTimeout> | undefined;
  const timeout = new Promise<never>((_resolve, reject) => {
    timer = setTimeout(() => reject(new Error(`${command} 이 답하지 않았습니다`)), LOGIN_CHECK_TIMEOUT_MS);
  });
  try {
    return await Promise.race([call(command, args), timeout]);
  } finally {
    clearTimeout(timer);
  }
}

/** 로그인한 회원이 올린 영상인지. 확인하지 못하면(오프라인, 옛 서버 등) "unknown" 이고 던지지 않는다. */
export async function ownsRecorded(id: number, call: InvokeFn = invoke): Promise<LoginCheck> {
  try {
    const answer = await callWithTimeout(call, "owns_recorded", { id });
    return typeof answer === "boolean" ? answer : "unknown";
  } catch {
    return "unknown";
  }
}

/** 영상을 지운다. 이미 지워졌어도 성공이다. 지웠다는 답을 받지 못하면 던진다. */
export async function deleteRecorded(id: number, call: InvokeFn = invoke): Promise<void> {
  await callWithTimeout(call, "delete_recorded", { id });
}
