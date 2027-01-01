/**
 * 다시 보기 화면의 버튼을 누르면 그 자리에 펼쳐지는 칸: 확인, 글 고치기, 신고, 차단.
 * window.confirm 을 쓰지 않는다: 웹뷰의 confirm 은 플랫폼마다 다르게 동작해 묻지 않고 지나갈 수 있는데, 삭제와 신고는 되돌릴 수 없다.
 */
import { el } from "./dom";
import { failureText, REPORT_REASONS, type ReplayApi, type ReportTarget } from "./replay-api";

/** 누르면 onClick 을 부르는 버튼. */
export function button(text: string, className: string, onClick: () => void): HTMLButtonElement {
  const node = el("button", { className, text, attrs: { type: "button" } });
  node.addEventListener("click", onClick);
  return node;
}

/** 버튼 줄. 버튼을 누르면 줄 대신 칸이 펼쳐지고, 닫으면 줄로 돌아온다. */
export interface ActionArea {
  node: HTMLElement;
  /** 줄 대신 칸을 펼친다. */
  open(panel: HTMLElement): void;
  /** 칸을 닫고 눌렀던 버튼으로 초점을 돌려놓는다. */
  close(): void;
}

/** 버튼 줄을 만든다. 각 버튼은 이름과, 누르면 펼칠 칸을 만드는 함수다. */
export function actionArea(
  actions: readonly { text: string; className?: string; panel: (area: ActionArea) => HTMLElement }[],
): ActionArea {
  let pressed: HTMLElement | null = null;
  const row = el("div", { className: "actions" });
  const node = el("div", { className: "action-area" }, [row]);
  const area: ActionArea = {
    node,
    open(panel) {
      node.replaceChildren(panel);
      // 누른 버튼이 사라지므로 초점을 옮긴다. 확인 칸은 엔터를 이어 눌러도 실행되지 않게 취소에 autofocus 를 둔다
      panel.querySelector<HTMLElement>("[data-first]")?.focus();
    },
    close() {
      node.replaceChildren(row);
      pressed?.focus();
    },
  };
  for (const action of actions) {
    const b = button(action.text, action.className ?? "button button-secondary button-small", () => {
      pressed = b;
      area.open(action.panel(area));
    });
    row.append(b);
  }
  return area;
}

/** 칸 하나에 필요한 것. run 이 실패하면 칸을 연 채 이유를 보이고 다시 누를 수 있게 한다. */
interface PanelOptions {
  /** 화면 낭독기가 읽을 칸의 이름. */
  label: string;
  content: Node[];
  submit: string;
  busy: string;
  /** 처리됐는지 모를 때의 안내. */
  unsure: string;
  run: () => Promise<void>;
  onCancel: () => void;
  /** 처음 초점을 취소에 둔다(되돌릴 수 없는 일). */
  cancelFirst?: boolean;
}

/** 내용과 실행·취소 버튼이 있는 칸. 폼이라 입력 칸의 필수 검사를 브라우저가 해 준다. */
function panel(o: PanelOptions): HTMLFormElement {
  const error = el("p", { className: "panel-error", attrs: { role: "alert" } });
  const submit = el("button", { className: "button button-small", text: o.submit, attrs: { type: "submit" } });
  const cancel = button("취소", "button button-ghost button-small", o.onCancel);
  if (o.cancelFirst) cancel.dataset.first = "";
  const form = el("form", { className: "panel", attrs: { "aria-label": o.label } }, [
    ...o.content,
    el("div", { className: "actions" }, [submit, cancel]),
    error,
  ]);
  form.addEventListener("submit", (e) => {
    e.preventDefault(); // 폼을 실제로 보내면 앱 화면이 새로 열린다
    if (submit.disabled) return;
    // 답을 기다리는 동안 두 번 보내거나 취소한 것처럼 보이지 않게 둘 다 막는다
    submit.disabled = cancel.disabled = true;
    submit.textContent = o.busy;
    error.textContent = "";
    o.run().catch((reason: unknown) => {
      submit.disabled = cancel.disabled = false;
      submit.textContent = o.submit;
      error.textContent = failureText(reason, o.unsure);
    });
  });
  return form;
}

/** 지우기 전에 묻는 칸. */
export function deletePanel(question: string, unsure: string, run: () => Promise<void>, onCancel: () => void): HTMLElement {
  return panel({
    label: "삭제 확인", content: [el("p", { text: question })], submit: "지우기", busy: "지우는 중…", unsure, run, onCancel,
    cancelFirst: true,
  });
}

/** 글을 고치는 칸. multiline 이면 여러 줄(댓글), 아니면 한 줄(제목)이다. */
export function editPanel(
  o: { label: string; value: string; maxLength: number; multiline: boolean },
  save: (text: string) => Promise<void>,
  onCancel: () => void,
): HTMLElement {
  const attrs = { maxlength: String(o.maxLength), required: "", "data-first": "" };
  const input = o.multiline ? el("textarea", { attrs: { ...attrs, rows: "3" } }) : el("input", { attrs: { ...attrs, type: "text" } });
  input.value = o.value;
  return panel({
    label: o.label,
    content: [el("label", { text: o.label }, [input])],
    submit: "저장", busy: "저장하는 중…",
    unsure: "저장했는지 확인하지 못했어요. 인터넷 연결을 확인하고 다시 해 주세요.",
    run: () => save(input.value),
    onCancel,
  });
}

/** 신고 칸. what 은 무엇을 신고하는지 보이는 글(제목, 닉네임, 댓글)이다. */
export function reportPanel(
  api: ReplayApi,
  target: ReportTarget,
  id: number,
  what: string,
  onDone: () => void,
  onCancel: () => void,
): HTMLElement {
  const reasons = REPORT_REASONS.map(([name, label], i) =>
    el("label", { className: "choice" }, [
      el("input", { attrs: { type: "radio", name: "reason", value: name, required: "", ...(i === 0 ? { "data-first": "" } : {}) } }),
      el("span", { text: label }),
    ]),
  );
  const description = el("textarea", {
    attrs: { rows: "3", maxlength: "200", placeholder: "운영자가 알아야 할 내용이 있으면 적어 주세요" },
  });
  const form: HTMLElement = panel({
    label: "신고",
    content: [
      el("p", { className: "panel-target", text: what }),
      el("p", { className: "panel-note", text: "신고한 사람이 누구인지는 상대에게 알리지 않아요. 운영자가 24시간 안에 확인해요." }),
      el("fieldset", { className: "choices" }, [el("legend", { text: "신고 사유" }), ...reasons]),
      el("label", { text: "설명 (선택, 200자까지)" }, [description]),
    ],
    submit: "신고하기", busy: "보내는 중…",
    // 같은 대상은 한 번만 접수되므로 다시 눌러도 두 건이 되지 않는다
    unsure: "신고를 받았는지 확인하지 못했어요. 인터넷 연결을 확인하고 다시 해 주세요.",
    run: async () => {
      const reason = form.querySelector<HTMLInputElement>("input[name=reason]:checked")?.value ?? "";
      await api.report(target, id, reason, description.value);
      onDone();
    },
    onCancel,
  });
  return form;
}

/** 차단 칸: 누구를 차단하는지, 무엇이 달라지는지 알리고 묻는다. */
export function blockPanel(nickname: string, run: () => Promise<void>, onCancel: () => void): HTMLElement {
  return panel({
    label: "차단 확인",
    content: [
      el("p", { text: `${nickname} 님을 차단할까요?` }),
      el("ul", { className: "panel-note" }, [
        el("li", { text: "이 회원이 쓴 댓글이 내 화면에 보이지 않아요." }),
        el("li", { text: "방송 목록(웹)에서 이 회원의 방송이 보이지 않아요." }),
        el("li", { text: "이 회원은 내 방송에 댓글을 쓸 수 없어요." }),
      ]),
      el("p", { className: "panel-note", text: "차단한 사실은 상대에게 알리지 않아요. 내 계정에서 언제든 해제할 수 있어요." }),
    ],
    submit: "차단하기", busy: "차단하는 중…",
    unsure: "차단했는지 확인하지 못했어요. 인터넷 연결을 확인하고 다시 해 주세요.",
    run, onCancel, cancelFirst: true,
  });
}

/** 로그인해야 할 수 있는 일을 비로그인으로 눌렀을 때의 칸. 신고 내용을 다 적은 뒤에야 거절당하지 않게 먼저 알린다. */
export function loginPanel(onLogin: () => void, onCancel: () => void): HTMLElement {
  const login = button("로그인", "button button-small", onLogin);
  login.dataset.first = "";
  // login-panel: 적던 글이 있는 칸과 달리, 로그인하고 돌아오면 닫아도 되는 칸임을 알린다
  return el("div", { className: "panel login-panel", attrs: { role: "group", "aria-label": "로그인 안내" } }, [
    el("p", { text: "로그인하면 할 수 있어요." }),
    el("div", { className: "actions" }, [login, button("취소", "button button-ghost button-small", onCancel)]),
  ]);
}
