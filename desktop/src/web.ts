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
}

const APP_NAME = "타닥 라이브";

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

export async function openInApp(
  url: string,
  title: string,
  api: WindowApi = tauriWindows,
  os: Platform = currentPlatform(),
): Promise<void> {
  const href = webUrl(url).href;
  // 모바일에는 WebviewWindow(새 창)가 없어서, 만들려 하면 실패해 기본 브라우저로 넘어가 버린다
  if (os !== "desktop") {
    api.navigate(href);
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
};
