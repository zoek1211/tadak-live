/**
 * 웹 화면(라이브 시청·로그인·댓글·장작 넣기)을 앱 안에서 연다.
 * 데스크톱은 새 창으로 열고 같은 화면은 같은 창을 다시 앞으로 가져온다. 창을 못 만들면 기본 브라우저로 연다.
 * 모바일은 창이 하나라 메인 웹뷰가 그 주소로 이동한다(로그인 쿠키도 이 웹뷰 하나에 남는다).
 * 어느 쪽이든 원격 웹 화면에는 앱 권한(Tauri IPC)이 없다(capabilities 에 원격 출처 없음).
 */
import { getAllWebviewWindows, WebviewWindow } from "@tauri-apps/api/webviewWindow";
import { openUrl } from "@tauri-apps/plugin-opener";
import { currentPlatform, type Platform } from "./platform";

export interface WindowApi {
  exists(label: string): Promise<boolean>;
  focus(label: string): Promise<void>;
  create(label: string, url: string, title: string): Promise<void>;
  openInBrowser(url: string): Promise<void>;
  /** 모바일: 지금 웹뷰(메인 창)를 그 주소로 이동한다. 한 줄짜리지만 여기 두어야 테스트가 실제 이동 없이 확인할 수 있다. */
  navigate(url: string): void;
  /** 그 주소의 서버에 닿는가(응답이 오면 상태 코드와 상관없이 닿은 것). */
  reachable(url: string): Promise<boolean>;
}

const APP_NAME = "타닥 라이브";

/** 연결 확인을 기다리는 최대 시간. 느린 망에서도 기다리다 지치지 않게 짧게 둔다. */
const REACHABLE_TIMEOUT_MS = 5000;

/** 모바일에서 웹 화면으로 이동하기 전 서버에 닿지 않을 때. 화면에 안내할 문구를 담는다. */
export class ServerUnreachableError extends Error {
  constructor() {
    super("서버에 연결하지 못했습니다. 인터넷 연결을 확인한 뒤 다시 시도해 주세요.");
    this.name = "ServerUnreachableError";
  }
}

function webUrl(url: string): URL {
  const parsed = new URL(url);
  if (parsed.protocol !== "https:" && parsed.protocol !== "http:") {
    throw new Error("웹 주소가 아닙니다.");
  }
  return parsed;
}

/** 창 이름: 경로 기반(예: /live/3 → web-live-3). Tauri 창 이름에 쓸 수 있는 글자만 남긴다. */
export function windowLabel(url: string): string {
  const path = webUrl(url).pathname.replace(/^\/+|\/+$/g, "");
  return path ? `web-${path.replace(/[^a-zA-Z0-9]+/g, "-")}` : "web-home";
}

/** 모바일에서 서버 연결을 확인하는 중인가(최대 5초). 그동안 다시 누른 것은 무시해 확인·이동이 두 번 일어나지 않게 한다. */
let checking = false;

export async function openInApp(
  url: string,
  title: string,
  api: WindowApi = tauriWindows,
  os: Platform = currentPlatform(),
): Promise<void> {
  const href = webUrl(url).href;
  // 모바일에는 WebviewWindow(새 창)가 없어서, 만들려 하면 실패해 기본 브라우저로 넘어가 버린다
  if (os !== "desktop") {
    if (checking) return;
    checking = true;
    try {
      // 닿지 않는 주소로의 이동은 오류 화면 없이 조용히 실패해(#55 탐색) 눌러도 반응이 없어 보인다. 먼저 확인하고 알린다
      if (!(await api.reachable(href))) throw new ServerUnreachableError();
      api.navigate(href);
    } finally {
      checking = false; // 실패해도 다시 누를 수 있게
    }
    return;
  }
  const label = windowLabel(href);
  if (await api.exists(label)) {
    await api.focus(label);
    return;
  }
  try {
    await api.create(label, href, `${title} · ${APP_NAME}`);
  } catch {
    await api.openInBrowser(href);
  }
}

export async function openInBrowser(url: string, api: WindowApi = tauriWindows): Promise<void> {
  await api.openInBrowser(webUrl(url).href);
}

export const tauriWindows: WindowApi = {
  async exists(label) {
    return (await getAllWebviewWindows()).some((w) => w.label === label);
  },
  async focus(label) {
    const w = (await getAllWebviewWindows()).find((x) => x.label === label);
    await w?.unminimize();
    await w?.setFocus();
  },
  create(label, url, title) {
    return new Promise((resolve, reject) => {
      const w = new WebviewWindow(label, { url, title, width: 1200, height: 820, minWidth: 600, minHeight: 480 });
      w.once("tauri://created", () => resolve());
      w.once("tauri://error", (e) => reject(new Error(String(e.payload))));
    });
  },
  openInBrowser(url) {
    return openUrl(url);
  },
  navigate(url) {
    window.location.href = url;
  },
  async reachable(url) {
    // 서버의 공개 목록 API 로 확인한다: 앱 화면(tauri://localhost)에서 부를 수 있게 CORS 가 열려 있다(SecurityConfig)
    try {
      await fetch(new URL("/api/broadcasts", url), {
        cache: "no-store",
        signal: AbortSignal.timeout(REACHABLE_TIMEOUT_MS),
      });
      return true;
    } catch {
      return false;
    }
  },
};
