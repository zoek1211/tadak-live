/** 앱 진입점: 목록을 불러와 그리고, 30초마다·창이 다시 앞으로 올 때 새로 불러온다. */
import "./fonts";
import { ApiError, fetchBroadcasts } from "./api";
import { API_BASE } from "./config";
import type { RecordedItem } from "./api";
import { renderHeaderActions } from "./header";
import { renderList, type ListHandlers, type ListState } from "./list";
import { createNav, type Nav } from "./nav";
import { renderPlayer } from "./player";
import { openInApp, openInBrowser } from "./web";

export const APP_TITLE = "타닥 라이브";
const REFRESH_MS = 30_000;

let state: ListState = { kind: "loading" };
/** 화면 기록. 지금 보는 녹화방송은 history 에 있다(없으면 목록 화면). start() 에서 만든다: 테스트가 이 파일을 import 할 때 window.history 에 손대지 않게. */
let nav: Nav;
let loading = false;

/** 지금 보는 녹화방송(없으면 목록 화면). 플레이어를 보는 동안 목록 새로 고침이 화면을 덮지 않는다. */
function playing(): RecordedItem | null {
  return nav.current()?.item ?? null;
}

const handlers: ListHandlers = {
  onOpenLive: (item) => void openInApp(item.watchUrl, item.title),
  onOpenLiveInBrowser: (item) => void openInBrowser(item.watchUrl),
  onOpenRecorded: (item) => {
    nav.openPlayer(item);
    render();
  },
  onRetry: () => void load(),
};

function root(): HTMLElement {
  return document.getElementById("app")!;
}

function render(): void {
  const item = playing();
  if (item) {
    renderPlayer(root(), item, {
      // 다시 그리기는 popstate 처리기가 한다. 버튼·스와이프·Android 뒤로 가기가 같은 길을 타게 한다
      onBack: () => nav.back(),
      onOpenWeb: (item) => void openInApp(item.watchUrl, item.title),
      onOpenInBrowser: (item) => void openInBrowser(item.watchUrl),
    });
    return;
  }
  renderList(root(), state, handlers);
}

async function load(): Promise<void> {
  if (loading) return;
  loading = true;
  try {
    state = { kind: "ok", data: await fetchBroadcasts(API_BASE) };
  } catch (e) {
    // 이미 목록이 보이면 일시 오류로 화면을 지우지 않는다
    if (state.kind !== "ok") {
      state = { kind: "error", message: e instanceof ApiError ? e.message : "방송 목록을 불러오지 못했습니다." };
    }
  } finally {
    loading = false;
    if (!playing()) render();
  }
}

function start(): void {
  document.title = APP_TITLE;
  nav = createNav(window.history);
  // 뒤로·앞으로 이동(버튼의 history.back 포함)마다 기록이 가리키는 화면을 다시 그린다
  window.addEventListener("popstate", render);
  renderHeaderActions(document.getElementById("header-actions")!, API_BASE, {
    openWeb: (url, title) => void openInApp(url, title),
  });
  render();
  void load();
  setInterval(() => void load(), REFRESH_MS);
  window.addEventListener("focus", () => void load());
  document.addEventListener("visibilitychange", () => {
    if (document.visibilityState === "visible") void load();
  });
}

if (typeof window !== "undefined" && !import.meta.env.VITEST) {
  window.addEventListener("DOMContentLoaded", start);
}
