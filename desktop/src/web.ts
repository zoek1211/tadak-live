/**
 * 웹 화면(라이브 시청·로그인·댓글·장작 넣기)을 앱 안에서 연다.
 * 앱 창은 휴대폰도 데스크톱도 하나라, 새 창을 만들지 않고 메인 웹뷰가 그 주소로 이동한다(#117). 로그인 쿠키도 이 웹뷰 하나에 남는다.
 * 돌아오는 길은 서버가 그리는 "앱 목록으로" 막대와 뒤로 가기다. 원격 웹 화면에는 앱 권한(Tauri IPC)이 없다(capabilities 에 원격 출처 없음).
 */
import { openUrl } from "@tauri-apps/plugin-opener";

/** 웹 화면을 여는 데 쓰는 바깥 기능. 테스트가 실제로 이동하거나 브라우저를 열지 않게 가짜로 바꿔 끼운다. */
export interface WebApi {
  openInBrowser(url: string): Promise<void>;
  /** 지금 웹뷰(메인 창)를 그 주소로 이동한다. 한 줄짜리지만 여기 두어야 테스트가 실제 이동 없이 확인할 수 있다. */
  navigate(url: string): void;
  /** 그 주소의 서버에 닿는가(응답이 오면 상태 코드와 상관없이 닿은 것). */
  reachable(url: string): Promise<boolean>;
}

/** 연결 확인을 기다리는 최대 시간. 느린 망에서도 기다리다 지치지 않게 짧게 둔다. */
const REACHABLE_TIMEOUT_MS = 5000;

/** 웹 화면으로 이동하기 전 서버에 닿지 않을 때. 화면에 안내할 문구를 담는다. */
export class ServerUnreachableError extends Error {
  constructor() {
    super("서버에 연결하지 못했어요. 인터넷 연결을 확인한 뒤 다시 해 주세요.");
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

/** 서버 연결을 확인하는 중인가(최대 5초). 그동안 다시 누른 것은 무시해 확인·이동이 두 번 일어나지 않게 한다. */
let checking = false;

/** 웹 화면을 앱 창에서 연다(같은 창 이동). 서버에 닿지 않으면 이동하지 않고 ServerUnreachableError 를 던진다. */
export async function openInApp(url: string, api: WebApi = tauriWeb): Promise<void> {
  const href = webUrl(url).href;
  if (checking) return;
  checking = true;
  try {
    // 닿지 않는 주소로의 이동은 오류 화면 없이 조용히 실패해(#55 탐색) 눌러도 반응이 없어 보인다. 먼저 확인하고 알린다
    if (!(await api.reachable(href))) throw new ServerUnreachableError();
    api.navigate(href);
  } finally {
    checking = false; // 실패해도 다시 누를 수 있게
  }
}

/** 웹 화면을 기본 브라우저로 연다. 앱 창은 그대로 있다. */
export async function openInBrowser(url: string, api: WebApi = tauriWeb): Promise<void> {
  await api.openInBrowser(webUrl(url).href);
}

/** 실제 앱에서 쓰는 WebApi. */
export const tauriWeb: WebApi = {
  openInBrowser(url) {
    return openUrl(url);
  },
  navigate(url) {
    window.location.href = url;
  },
  async reachable(url) {
    // AbortSignal.timeout 은 쓰지 않는다: Safari 16 부터라 최소 지원 버전(macOS 11, iOS 15)의 WebKit 에는 없다(#117)
    const target = new URL("/api/broadcasts", url);
    const abort = new AbortController();
    const timer = setTimeout(() => abort.abort(), REACHABLE_TIMEOUT_MS);
    // 서버의 공개 목록 API 로 확인한다: 앱 화면(tauri://localhost)에서 부를 수 있게 CORS 가 열려 있다(SecurityConfig)
    try {
      await fetch(target, {
        cache: "no-store",
        signal: abort.signal,
      });
      return true;
    } catch {
      return false; // fetch 만 감싼다: 다른 코드 오류까지 "연결 실패"로 바꾸면 원인이 숨는다
    } finally {
      clearTimeout(timer);
    }
  },
};
