/**
 * 상단 오른쪽 메뉴. 웹 머리글(layout.html header)과 같은 순서·모양: 불 피우기, 영상 올리기, 로그인, 회원가입(로그인했으면 내 계정).
 * 앱에는 자체 로그인·가입·방송 화면이 없고(의도 문서), 모두 서버의 웹 화면을 앱 안 창으로 연다.
 * 앱의 웹 창들은 로그인 상태(쿠키)를 함께 쓰므로 한 번 로그인하면 시청·댓글·장작 넣기 창도 로그인된 채로 열린다.
 * 로그인 여부는 login-state.ts 가 확인해 넘겨준다. 앱은 참·거짓만 알아서 웹처럼 닉네임을 보이지 못하고 "내 계정"으로 쓴다.
 * 휴대폰 앱(iOS·Android) 1.0 은 송출하지 않으므로(SPEC-mobile-app.md 가정 8: 카메라·마이크 권한 없음) 불 피우기를 빼고 그린다.
 */
import { el } from "./dom";

export interface HeaderHandlers {
  openWeb(url: string, title: string): void;
}

/** 머리글 메뉴 한 칸. mobileClassName 이 있으면 휴대폰 앱(canGoLive=false)에서는 그 모양을 쓴다 */
interface HeaderLink {
  readonly text: string;
  readonly title: string;
  readonly path: string;
  readonly className: string;
  readonly mobileClassName?: string;
  /** 있으면 로그인 여부가 이 값과 같을 때만 보인다. 없으면 늘 보인다 */
  readonly whenLoggedIn?: boolean;
}

/**
 * 버튼 글자, 연 창의 제목, 서버 경로, 모양(웹 .button 변형). 버튼 모양은 불 피우기 하나만 두고 나머지는 글자 링크(ghost)다.
 * 영상 올리기는 메뉴 줄이 짧도록 줄인 이름이라, 창 제목은 도착 화면 제목("다시 보기 올리기")을 쓴다.
 * 휴대폰 앱은 불 피우기가 빠져 메뉴에 버튼 모양이 하나도 없게 되므로, 맨 앞의 영상 올리기만 테두리 버튼으로 그린다
 */
const LINKS: readonly HeaderLink[] = [
  { text: "불 피우기", title: "불 피우기", path: "/live/new", className: "button" },
  { text: "영상 올리기", title: "다시 보기 올리기", path: "/broadcasts/new", className: "button button-ghost", mobileClassName: "button button-secondary" },
  { text: "로그인", title: "로그인", path: "/login", className: "button button-ghost", whenLoggedIn: false },
  { text: "회원가입", title: "회원가입", path: "/signup", className: "button button-ghost", whenLoggedIn: false },
  // 로그아웃은 따로 두지 않는다: 내 정보 화면의 웹 머리글에 있고, 로그아웃은 CSRF 토큰이 든 폼이라 앱이 대신 보낼 수 없다
  { text: "내 계정", title: "내 정보", path: "/account", className: "button button-ghost", whenLoggedIn: true },
];

/**
 * 머리글 메뉴 버튼을 root 안에 그린다. 누르면 apiBase + 경로의 웹 화면을 연다.
 * canGoLive 가 false(휴대폰 앱)면 송출 화면으로 가는 불 피우기를 빼고, 남은 버튼 중 첫 번째(영상 올리기)가 맨 앞에 온다.
 * 그때는 각 칸의 mobileClassName(있으면)으로 그린다. loggedIn 이면 로그인·회원가입 대신 내 계정을 둔다(모르면 false)
 */
export function renderHeaderActions(root: HTMLElement, apiBase: string, h: HeaderHandlers, canGoLive = true, loggedIn = false): void {
  const links = LINKS.filter(({ path }) => canGoLive || path !== "/live/new")
    .filter(({ whenLoggedIn }) => whenLoggedIn === undefined || whenLoggedIn === loggedIn);
  root.replaceChildren(
    ...links.map(({ text, title, path, className, mobileClassName }) => {
      const shape = !canGoLive && mobileClassName ? mobileClassName : className;
      const button = el("button", { className: shape, text, attrs: { type: "button" } });
      button.addEventListener("click", () => h.openWeb(`${apiBase}${path}`, title));
      return button;
    }),
  );
}
