/** 앱 진입점: 목록을 불러와 그리고, 30초마다·창이 다시 앞으로 올 때 새로 불러온다. */
import "./fonts";
import { ApiError, fetchBroadcasts } from "./api";
import { stars } from "./art";
import { API_BASE } from "./config";
import type { BroadcastList, RecordedItem } from "./api";
import { renderHeaderActions } from "./header";
import { renderList, type ListHandlers, type ListState } from "./list";
import { watchLogin } from "./login-state";
import { createNav, type Nav } from "./nav";
import { applyAppUserAgent, currentPlatform } from "./platform";
import { renderPlayer, type PlayerView } from "./player";
import { deleteRecorded, ownsRecorded } from "./recorded-delete";
import { createReplayApi } from "./replay-api";
import { showNotice } from "./notice";
import { openInApp, openInBrowser, ServerUnreachableError } from "./web";

export const APP_TITLE = "타닥 라이브";
const REFRESH_MS = 30_000;

let state: ListState = { kind: "loading" };
/** 화면 기록. 지금 보는 녹화방송은 history 에 있다(없으면 목록 화면). start() 에서 만든다: 테스트가 이 파일을 import 할 때 window.history 에 손대지 않게. */
let nav: Nav;
/** 지금 진행 중인 목록 받기. 겹쳐 부르면(자동 새로 고침 중에 로고를 누르는 등) 요청을 또 보내지 않고 같은 결과를 함께 기다린다. */
let inFlight: Promise<string | null> | null = null;
/**
 * 웹뷰 UA 에 앱 표시를 붙이는 일(#110). start() 에서 시작하고, 웹 화면으로 가기 전에 끝나기를 기다린다:
 * 첫 이동 요청부터 표시가 실려야 서버(#58)가 앱 화면으로 알아본다. 실패하거나 끝나지 않아도 여는 일은 막지 않는다
 * (어디서 열지는 openWeb 이 userAgentMarked 를 보고 정한다). 끝나지 않는 경우는 USER_AGENT_WAIT_MS 까지만 기다린다.
 */
let userAgentReady: Promise<void> = Promise.resolve();
/** 앱 표시를 붙였는가. 제한 시간이 지난 뒤에 붙어도 true 가 되어 그다음부터는 앱 창에서 연다. */
let userAgentMarked = false;
/** UA 붙이기를 기다리는 최대 시간(앱 시작부터). 명령은 보통 몇 ms 라 넉넉하고, IPC 가 응답하지 않아도 이동이 멈추지 않게 한다. */
export const USER_AGENT_WAIT_MS = 1_000;
/** 지금 화면에 그려 둔 녹화방송 id(목록이면 null). 플레이어를 보는 동안 목록 새로 고침이 화면(재생 중인 영상)을 덮지 않게 한다. */
let shownId: number | null = null;
/** 지금 그려 둔 플레이어(목록이면 null). 로그인이 바뀌었을 수 있을 때 내 영상인지와 댓글을 다시 확인하는 데 쓴다. */
let player: PlayerView | null = null;
/** 이 앱에서 지운 녹화방송 id. 지우기 전에 보낸 목록 요청의 답이 늦게 와도 지운 영상이 다시 나타나지 않게 거른다. */
const deletedIds = new Set<number>();

/**
 * 기록이 가리키는 녹화방송을 지금 받아 둔 목록에서 찾는다. 기록에는 id 만 있어서, 새로 고침 뒤 목록을 받기 전이거나
 * 그사이 방송이 삭제되면 못 찾는다. 그때는 목록 화면을 보여 준다(영상이 안 나오는 플레이어를 남기지 않는다).
 * 목록을 받았는데도 못 찾았다면 기록도 목록 상태로 고친다: 화면은 목록인데 nav.current() 는 플레이어라고 답하는 어긋남을 없앤다.
 */
function playing(): RecordedItem | null {
  const view = nav.current();
  if (!view || state.kind !== "ok") return null;
  const found = state.data.recorded.find((r) => r.id === view.id) ?? null;
  if (!found) nav.clear();
  return found;
}

/**
 * 웹 화면을 앱 안에서 연다. 데스크톱에서 앱 표시를 못 붙였으면 기본 브라우저로 연다: 표시가 없으면 서버가 "앱 목록으로" 막대를
 * 그리지 않고 막힌 결제 버튼을 그려, 창이 하나인 앱에서 돌아갈 길이 안 보인다(#117). 휴대폰은 지금처럼 이동한다(Android 는 시스템 뒤로 가기가 있다).
 */
async function openMarked(url: string): Promise<void> {
  await userAgentReady;
  if (userAgentMarked || currentPlatform() !== "desktop") {
    await openInApp(url);
    return;
  }
  await openInBrowser(url);
  showNotice("앱 안에서 열 준비가 되지 않아 브라우저로 열었어요. 앱을 다시 켜면 앱 안에서 열려요.");
}

/** 웹 화면을 열고 상태를 알린다. 열지 못하면(서버에 닿지 않음 등) 화면 위 안내로 알린다. */
function openWeb(url: string): void {
  // 이동하기 전에 서버 연결을 확인한다(최대 5초). 그동안 눌러도 반응이 없어 보이지 않게 먼저 알린다
  showNotice("화면을 여는 중이에요…");
  openMarked(url).catch((e: unknown) => {
    showNotice(e instanceof ServerUnreachableError ? e.message : "화면을 열지 못했어요. 잠시 뒤 다시 해 주세요.");
  });
}

/** 다시 보기 화면의 댓글·제목 수정·신고·차단. */
const replayApi = createReplayApi();

/** 이 앱에서 불 피우기(송출)를 보여도 되는지. Android 앱은 아직 카메라·마이크 권한이 없어 뺀다(#99, SPEC-mobile-app.md 가정 8) */
const canGoLive = (): boolean => currentPlatform() !== "android";

const handlers: ListHandlers = {
  onOpenLive: (item) => openWeb(item.watchUrl),
  onOpenLiveInBrowser: (item) => void openInBrowser(item.watchUrl),
  onOpenRecorded: (item) => {
    // Android 는 앱 화면에서 로그인한 일을 아직 할 수 없어(#99) 댓글·수정이 되는 웹 화면을 바로 연다
    if (currentPlatform() === "android") {
      openWeb(item.watchUrl);
      return;
    }
    nav.openPlayer(item);
    render();
  },
  // 불 피우기·다시 보기 올리기 같은 서버 웹 화면. 목록이 주는 경로에 서버 주소를 붙인다
  onOpenWeb: (path) => openWeb(`${API_BASE}${path}`),
  onRetry: () => void load(),
};

function root(): HTMLElement {
  return document.getElementById("app")!;
}

/** 내 녹화방송을 지우고 목록으로 돌아간다. 지우지 못하면 던진다(플레이어가 안내한다). */
async function removeRecorded(item: RecordedItem): Promise<void> {
  await deleteRecorded(item.id);
  deletedIds.add(item.id);
  if (state.kind === "ok") state = { kind: "ok", data: withoutDeleted(state.data) };
  showNotice("다시 보기를 지웠어요.");
  // 답을 기다리는 사이 다른 화면으로 갔을 수 있다. 아직 이 영상이면 뒤로 가고(popstate 가 목록을 그린다), 목록이면 다시 그린다
  if (shownId === item.id) nav.back();
  else if (shownId === null) render();
}

/** 고친 제목을 받아 둔 목록에도 넣는다. 다음 새로 고침(30초) 전에 목록으로 돌아가도 새 제목이 보이게. */
function renameRecorded(item: RecordedItem, title: string): void {
  if (state.kind !== "ok") return;
  const recorded = state.data.recorded.map((r) => (r.id === item.id ? { ...r, title } : r));
  state = { kind: "ok", data: { ...state.data, recorded } };
}

/** 이 앱에서 지운 녹화방송을 뺀 목록. */
function withoutDeleted(data: BroadcastList): BroadcastList {
  return { ...data, recorded: data.recorded.filter((r) => !deletedIds.has(r.id)) };
}

function render(): void {
  const item = playing();
  shownId = item?.id ?? null;
  if (item) {
    player = renderPlayer(root(), item, {
      // 다시 그리기는 popstate 처리기가 한다. 버튼·스와이프·Android 뒤로 가기가 같은 길을 타게 한다
      onBack: () => nav.back(),
      onOpenWeb: (item) => openWeb(item.watchUrl),
      onOpenInBrowser: (item) => void openInBrowser(item.watchUrl),
      isMine: (item) => ownsRecorded(item.id),
      onDelete: removeRecorded,
      onRenamed: renameRecorded,
      onLogin: () => openWeb(`${API_BASE}/login`),
      notify: showNotice,
      api: replayApi,
    }, currentPlatform() === "desktop");
    return;
  }
  player = null;
  renderList(root(), state, handlers, canGoLive());
}

/**
 * 머리글 로고를 눌렀을 때(#116). 다시 보기 화면이면 목록으로 돌아가고("← 목록으로" 버튼과 같은 nav.back 길: 다시 그리기는 popstate 처리기가 한다),
 * 목록 화면이면 목록을 새로 받고 결과를 안내로 알린다. 30초 자동 새로 고침이나 당겨서 새로 고침(iOS, #109)을 기다리지 않고 바로 받고 싶을 때 쓴다.
 *
 * 기록(nav.current())이 아니라 지금 그린 화면(shownId)으로 가른다: 둘은 어긋날 수 있다. 다시 보기 중에 앱이 다시 시작됐는데 첫 받기가 실패하면
 * 화면은 오류 목록인데 기록은 플레이어다. 이때 기록을 따르면 다시 받기 대신 뒤로 가 버리고, 앞 기록이 없으면 앱 밖으로 나간다.
 */
function onBrand(): void {
  if (shownId !== null) {
    nav.back();
    return;
  }
  // 로고는 "목록으로"라는 뜻이니 기록도 목록으로 맞춘다. 그래야 받은 뒤 기록의 녹화방송 플레이어가 아니라 목록이 그려진다
  if (nav.current()) nav.clear();
  // 자동 새로 고침과 달리 사용자가 직접 요청했으니, 목록이 그대로여도 받았는지·못 받았는지 알린다
  void load().then((error) => showNotice(error ?? "목록을 새로 받았어요."));
}

/**
 * 목록을 받아 그린다. 성공이면 null, 실패면 사용자에게 보일 문구를 돌려준다(로고 새로 고침이 안내에 쓴다).
 * 이미 받는 중이면 새 요청을 보내지 않고 그 결과를 돌려준다.
 */
function load(): Promise<string | null> {
  inFlight ??= fetchAndRender().finally(() => {
    inFlight = null;
  });
  return inFlight;
}

async function fetchAndRender(): Promise<string | null> {
  try {
    state = { kind: "ok", data: withoutDeleted(await fetchBroadcasts(API_BASE)) };
    return null;
  } catch (e) {
    const message = e instanceof ApiError ? e.message : "방송 목록을 불러오지 못했어요.";
    // 이미 목록이 보이면 일시 오류로 화면을 지우지 않는다(실패는 돌려준 문구로만 알린다)
    if (state.kind !== "ok") state = { kind: "error", message };
    return message;
  } finally {
    // 목록을 보는 중일 때만 다시 그린다. 새로 고침 직후라면 이제 목록이 있으니 기록의 녹화방송을 찾아 플레이어를 그린다
    if (shownId === null) render();
  }
}

/**
 * 앱을 시작한다. 보통은 DOMContentLoaded 에서 불리고, 연결 테스트(test/app.test.ts)는 직접 부른다.
 * 돌려주는 함수는 등록한 처리기와 타이머를 뗀다. 앱은 쓰지 않고, 테스트가 다음 테스트에 처리기를 남기지 않으려고 쓴다.
 */
export function start(): () => void {
  document.title = APP_TITLE;
  nav = createNav(window.history, window);
  // 실패는 경고만 남기고(catch), 끝나지 않으면 시간이 지나 풀린다(race). 어디서 열지는 openMarked 가 정한다
  userAgentMarked = false;
  userAgentReady = Promise.race([
    applyAppUserAgent().then(
      () => {
        userAgentMarked = true;
      },
      (e: unknown) => console.warn("앱 표시 User-Agent 를 붙이지 못했습니다", e),
    ),
    new Promise<void>((resolve) => setTimeout(resolve, USER_AGENT_WAIT_MS)),
  ]);
  // 뒤로·앞으로 이동(버튼의 history.back 포함)마다 기록이 가리키는 화면을 다시 그린다
  nav.onChange(render);
  // 웹과 같은 밤하늘의 별: body 맨 앞(머리글 뒤)에 깐다. 장식이라 aria-hidden(그림 데이터에 들어 있다)
  const sky = stars();
  document.body.prepend(sky);
  const drawHeader = (loggedIn: boolean) =>
    renderHeaderActions(document.getElementById("header-actions")!, API_BASE, { openWeb }, canGoLive(), loggedIn);
  // 먼저 비로그인 모양으로 그리고, 확인이 끝나면 고친다: 서버 답을 기다리느라 머리글이나 목록이 늦어지지 않게(#170)
  drawHeader(false);
  const stopWatchingLogin = watchLogin((loggedIn) => {
    drawHeader(loggedIn);
    void player?.refresh();
  });
  const brand = document.getElementById("brand")!;
  brand.addEventListener("click", onBrand);
  render();
  void load();
  const timer = setInterval(() => void load(), REFRESH_MS);
  // 다른 앱이나 웹 화면을 쓰다 돌아오면 목록과, 플레이어를 보고 있었으면 내 영상인지와 댓글을 새로 확인한다
  const refresh = () => {
    void load();
    void player?.refresh();
  };
  const onFocus = refresh;
  const onVisible = () => {
    if (document.visibilityState === "visible") refresh();
  };
  // 웹에서 로그인하고 뒤로 가기로 돌아오면 페이지가 멈춰 둔 그대로 되살아나 start() 를 다시 거치지 않는다
  const onPageShow = (e: PageTransitionEvent) => {
    if (e.persisted) refresh();
  };
  window.addEventListener("focus", onFocus);
  document.addEventListener("visibilitychange", onVisible);
  window.addEventListener("pageshow", onPageShow);
  return () => {
    nav.dispose();
    stopWatchingLogin();
    sky.remove();
    brand.removeEventListener("click", onBrand);
    clearInterval(timer);
    window.removeEventListener("focus", onFocus);
    document.removeEventListener("visibilitychange", onVisible);
    window.removeEventListener("pageshow", onPageShow);
  };
}

if (typeof window !== "undefined" && !import.meta.env.VITEST) {
  window.addEventListener("DOMContentLoaded", start);
}
