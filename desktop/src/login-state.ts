/**
 * 로그인 여부 확인(#170). 로그인 쿠키는 서버 출처의 것이라 이 화면(로컬 출처)은 읽을 수도, fetch 에 실을 수도 없다.
 * 그래서 Rust 명령(check_login, login_state.rs)이 웹뷰 쿠키를 실어 서버에 묻고, 여기에는 참·거짓만 온다.
 * 확인하지 못하면(모름) 화면에는 "로그인 안 함"으로 보인다: 머리글에 로그인 버튼이 보이는 것이 안전한 기본값이다.
 * 다만 답을 받은 것과는 구분해, 모름일 때만 몇 번 다시 묻는다.
 */
import { invoke } from "@tauri-apps/api/core";
import type { InvokeFn } from "./platform";

/** 답을 기다리는 최대 시간. Rust 쪽 제한(쿠키 2초 + 서버 5초)보다 조금 길다: 명령이 끝내 답하지 않는 경우만 여기서 끊는다. */
export const LOGIN_CHECK_TIMEOUT_MS = 8_000;

/**
 * 모름 뒤에 다시 묻기까지 기다리는 시간. 차례로 쓰고 다 쓰면 멈춘다: 네트워크가 잠깐 끊긴 경우를 스스로 고치기 위한 것이고,
 * 더 길게 끊기면 창으로 돌아올 때 다시 확인한다.
 */
export const RETRY_DELAYS_MS: readonly number[] = [5_000, 15_000, 30_000, 60_000];

/** 확인 결과. 서버가 답했으면 참·거짓, 답을 받지 못했으면 "unknown". */
export type LoginCheck = boolean | "unknown";

/** 지금 로그인돼 있는지 묻는다. 실패(오프라인, Tauri 밖)하거나 시간이 지나면 "unknown" 이고, 던지지 않는다. */
export async function checkLogin(call: InvokeFn = invoke): Promise<LoginCheck> {
  let timer: ReturnType<typeof setTimeout> | undefined;
  const timeout = new Promise<"unknown">((resolve) => {
    timer = setTimeout(() => resolve("unknown"), LOGIN_CHECK_TIMEOUT_MS);
  });
  try {
    const answer = await Promise.race([call("check_login", {}), timeout]);
    return typeof answer === "boolean" ? answer : "unknown";
  } catch {
    return "unknown";
  } finally {
    clearTimeout(timer);
  }
}

/**
 * 로그인 상태를 지금 확인하고, 첫 화면이 다시 앞으로 올 때마다 다시 확인한다. 상태가 바뀌면 onChange 를 부른다(처음은 비로그인으로 본다).
 * 돌려주는 함수는 확인을 그만둔다.
 *
 * 웹 화면에서 로그인·로그아웃하고 "앱 목록으로" 막대로 돌아오면 앱 화면이 새로 열리므로 시작할 때의 확인이 맡는다(#117).
 * 다시 확인하는 때: 창 포커스와 화면이 다시 보임(다른 앱을 쓰다 돌아옴. 그사이 세션이 끝났을 수 있다),
 * 뒤로 가기로 멈춰 있던 페이지가 되살아남(이때 페이지는 처음부터 다시 실행되지 않는다).
 * 목록처럼 30초마다 묻지는 않는다: 물을 때마다 서버 세션의 만료 시간이 늘어나, 앱을 켜 두기만 해도 세션이 끝나지 않게 된다.
 * 답을 받지 못했을 때만 RETRY_DELAYS_MS 대로 몇 번 더 묻고, 답(비로그인 포함)을 받으면 멈춘다.
 */
export function watchLogin(onChange: (loggedIn: boolean) => void, check: () => Promise<LoginCheck> = checkLogin): () => void {
  let known = false;
  // 가장 최근 확인의 번호. 겹친 확인을 합치지 않고 새로 보내되 옛 답은 버린다: 먼저 보낸 확인은 로그인하기 전의 답일 수 있다
  let latest = 0;
  let retryTimer: ReturnType<typeof setTimeout> | undefined;

  // retries: 이번 확인까지 다시 물은 횟수. 화면이 다시 앞으로 와서 부르면 0 부터 새로 센다
  const refresh = async (retries = 0): Promise<void> => {
    clearTimeout(retryTimer); // 지금 물으니 예약해 둔 확인은 필요 없다
    const mine = ++latest;
    const result = await check();
    if (mine !== latest) return;
    if (result === "unknown" && retries < RETRY_DELAYS_MS.length) {
      retryTimer = setTimeout(() => void refresh(retries + 1), RETRY_DELAYS_MS[retries]);
    }
    const loggedIn = result === true;
    if (loggedIn === known) return;
    known = loggedIn;
    onChange(loggedIn);
  };
  const onFocus = () => void refresh();
  const onVisible = () => {
    if (document.visibilityState === "visible") void refresh();
  };
  // 처음 열릴 때도 pageshow 가 오지만(persisted=false) 그때는 아래에서 이미 확인했다
  const onPageShow = (e: PageTransitionEvent) => {
    if (e.persisted) void refresh();
  };

  window.addEventListener("focus", onFocus);
  document.addEventListener("visibilitychange", onVisible);
  window.addEventListener("pageshow", onPageShow);
  void refresh();

  return () => {
    latest++; // 아직 오지 않은 답도 버린다
    clearTimeout(retryTimer);
    window.removeEventListener("focus", onFocus);
    document.removeEventListener("visibilitychange", onVisible);
    window.removeEventListener("pageshow", onPageShow);
  };
}
