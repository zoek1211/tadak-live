/**
 * 상단 오른쪽 메뉴. 웹 머리글(layout.html header)과 같은 순서·모양: 불 피우기, 영상 올리기, 로그인, 회원가입.
 * 앱에는 자체 로그인·가입·방송 화면이 없고(의도 문서), 모두 서버의 웹 화면을 앱 안 창으로 연다.
 * 앱의 웹 창들은 로그인 상태(쿠키)를 함께 쓰므로 한 번 로그인하면 시청·댓글·장작 넣기 창도 로그인된 채로 열린다.
 * 앱은 로그인 여부를 모르므로(쿠키는 웹 창에만 있다) 웹과 달리 로그인·회원가입을 늘 보인다.
 * 휴대폰 앱(iOS·Android) 1.0 은 송출하지 않으므로(SPEC-mobile-app.md 가정 8: 카메라·마이크 권한 없음) 불 피우기를 빼고 그린다.
 */
import { el } from "./dom";

export interface HeaderHandlers {
  openWeb(url: string, title: string): void;
}

/**
 * 버튼 글자, 연 창의 제목, 서버 경로, 모양(웹 .button 변형). 버튼 모양은 불 피우기 하나만 두고 나머지는 글자 링크(ghost)다.
 * 영상 올리기는 메뉴 줄이 짧도록 줄인 이름이라, 창 제목은 도착 화면 제목("다시 보기 올리기")을 쓴다
 */
const LINKS = [
  { text: "불 피우기", title: "불 피우기", path: "/live/new", className: "button" },
  { text: "영상 올리기", title: "다시 보기 올리기", path: "/broadcasts/new", className: "button button-ghost" },
  { text: "로그인", title: "로그인", path: "/login", className: "button button-ghost" },
  { text: "회원가입", title: "회원가입", path: "/signup", className: "button button-ghost" },
] as const;

/**
 * 머리글 메뉴 버튼을 root 안에 그린다. 누르면 apiBase + 경로의 웹 화면을 연다.
 * canGoLive 가 false(휴대폰 앱)면 송출 화면으로 가는 불 피우기를 빼고, 남은 버튼 중 첫 번째(영상 올리기)가 맨 앞에 온다.
 * 그때는 메뉴에 버튼 모양이 하나도 없게 되므로, 맨 앞의 영상 올리기만 테두리 버튼(secondary)으로 그려 할 일이 보이게 한다
 */
export function renderHeaderActions(root: HTMLElement, apiBase: string, h: HeaderHandlers, canGoLive = true): void {
  root.replaceChildren(
    ...LINKS.filter(({ path }) => canGoLive || path !== "/live/new").map(({ text, title, path, className }) => {
      const shape = !canGoLive && path === "/broadcasts/new" ? "button button-secondary" : className;
      const button = el("button", { className: shape, text, attrs: { type: "button" } });
      button.addEventListener("click", () => h.openWeb(`${apiBase}${path}`, title));
      return button;
    }),
  );
}
