import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { checkLogin, LOGIN_CHECK_TIMEOUT_MS, RETRY_DELAYS_MS, watchLogin, type LoginCheck } from "../src/login-state";

describe("checkLogin", () => {
  afterEach(() => vi.useRealTimers());

  it("Rust 명령의 참·거짓을 그대로 돌려준다", async () => {
    const call = vi.fn(async () => true);
    expect(await checkLogin(call)).toBe(true);
    expect(call).toHaveBeenCalledWith("check_login", {});
    expect(await checkLogin(async () => false)).toBe(false);
  });

  it("확인에 실패하면(오프라인, Tauri 밖) 비로그인과 구분해 모름으로 답한다", async () => {
    expect(await checkLogin(async () => Promise.reject("서버에 닿지 않음"))).toBe("unknown");
    // 참이 아닌 값은 믿지 않는다
    expect(await checkLogin(async () => "true")).toBe("unknown");
  });

  it("답이 오지 않으면 정해 둔 시간 뒤 모름으로 답한다", async () => {
    vi.useFakeTimers();
    const result = checkLogin(() => new Promise(() => {}));
    await vi.advanceTimersByTimeAsync(LOGIN_CHECK_TIMEOUT_MS);
    expect(await result).toBe("unknown");
  });
});

describe("watchLogin", () => {
  let stop: () => void = () => {};
  /** 아직 답하지 않은 확인들. 순서를 골라 답하게 해 늦게 온 답을 시험한다 */
  let pending: ((result: LoginCheck) => void)[];
  const check = () => new Promise<LoginCheck>((resolve) => pending.push(resolve));
  /** 밀린 promise 처리를 끝낸다 */
  const flush = () => new Promise((resolve) => setTimeout(resolve, 0));
  /** jsdom 에는 PageTransitionEvent 가 없어 persisted 만 붙인 이벤트로 흉내 낸다 */
  const pageShow = (persisted: boolean) => window.dispatchEvent(Object.assign(new Event("pageshow"), { persisted }));

  beforeEach(() => {
    pending = [];
  });

  afterEach(() => {
    stop();
    vi.restoreAllMocks();
  });

  it("시작할 때 한 번 확인하고, 상태가 바뀔 때만 알린다", async () => {
    const onChange = vi.fn();
    stop = watchLogin(onChange, check);
    expect(pending).toHaveLength(1);

    pending[0](true);
    await flush();
    expect(onChange.mock.calls).toEqual([[true]]);

    window.dispatchEvent(new Event("focus"));
    pending[1](true);
    await flush();
    // 같은 답이면 다시 그리지 않는다: 머리글 버튼에 있던 키보드 포커스가 사라지지 않게
    expect(onChange).toHaveBeenCalledTimes(1);
  });

  it("처음 답이 비로그인이면 알리지 않는다(머리글은 이미 로그인·회원가입이다)", async () => {
    const onChange = vi.fn();
    stop = watchLogin(onChange, check);
    pending[0](false);
    await flush();
    expect(onChange).not.toHaveBeenCalled();
  });

  it("창이 다시 앞으로 오거나, 다시 보이거나, 뒤로 가기로 되살아나면 다시 확인한다", () => {
    stop = watchLogin(vi.fn(), check);

    window.dispatchEvent(new Event("focus"));
    expect(pending).toHaveLength(2);
    document.dispatchEvent(new Event("visibilitychange"));
    expect(pending).toHaveLength(3);
    pageShow(true);
    expect(pending).toHaveLength(4);
  });

  it("가려질 때와 처음 열릴 때의 pageshow 에는 확인하지 않는다", () => {
    stop = watchLogin(vi.fn(), check);
    pageShow(false);
    vi.spyOn(document, "visibilityState", "get").mockReturnValue("hidden");
    document.dispatchEvent(new Event("visibilitychange"));
    expect(pending).toHaveLength(1);
  });

  it("늦게 온 옛 답은 버린다", async () => {
    const onChange = vi.fn();
    stop = watchLogin(onChange, check);
    window.dispatchEvent(new Event("focus"));

    pending[1](true); // 로그인한 뒤의 새 확인
    await flush();
    pending[0](false); // 로그인하기 전에 보낸 확인이 늦게 옴
    await flush();

    expect(onChange.mock.calls).toEqual([[true]]);
  });

  it("그만두면 처리기를 떼고, 남은 답도 알리지 않는다", async () => {
    const onChange = vi.fn();
    stop = watchLogin(onChange, check);
    stop();
    window.dispatchEvent(new Event("focus"));
    pending[0](true);
    await flush();
    expect(pending).toHaveLength(1);
    expect(onChange).not.toHaveBeenCalled();
  });

  describe("확인하지 못했을 때", () => {
    beforeEach(() => void vi.useFakeTimers());
    afterEach(() => void vi.useRealTimers());

    /** i 번째 확인에 답하고 그 뒤처리까지 끝낸다 */
    const answer = async (i: number, result: LoginCheck) => {
      pending[i](result);
      await vi.advanceTimersByTimeAsync(0);
    };

    it("비로그인으로 보이다가, 다시 물어 답을 받으면 스스로 고친다", async () => {
      const onChange = vi.fn();
      stop = watchLogin(onChange, check);
      await answer(0, true);
      window.dispatchEvent(new Event("focus")); // 네트워크가 잠깐 끊긴 순간에 돌아옴
      await answer(1, "unknown");
      expect(onChange.mock.calls).toEqual([[true], [false]]);

      await vi.advanceTimersByTimeAsync(RETRY_DELAYS_MS[0]);
      await answer(2, true);
      expect(onChange.mock.calls).toEqual([[true], [false], [true]]);
    });

    it("답을 받으면 더 묻지 않는다(비로그인도 답이다). 세션을 계속 늘리지 않게", async () => {
      stop = watchLogin(vi.fn(), check);
      await answer(0, "unknown");
      await vi.advanceTimersByTimeAsync(RETRY_DELAYS_MS[0]);
      await answer(1, false);
      await vi.advanceTimersByTimeAsync(3_600_000);
      expect(pending).toHaveLength(2);
    });

    it("정해 둔 횟수까지만 다시 묻고, 창으로 돌아오면 횟수를 새로 센다", async () => {
      stop = watchLogin(vi.fn(), check);
      await answer(0, "unknown");
      for (const [i, delay] of RETRY_DELAYS_MS.entries()) {
        await vi.advanceTimersByTimeAsync(delay);
        await answer(i + 1, "unknown");
      }
      await vi.advanceTimersByTimeAsync(3_600_000);
      expect(pending).toHaveLength(1 + RETRY_DELAYS_MS.length);

      window.dispatchEvent(new Event("focus"));
      await answer(pending.length - 1, "unknown");
      await vi.advanceTimersByTimeAsync(RETRY_DELAYS_MS[0]);
      expect(pending).toHaveLength(3 + RETRY_DELAYS_MS.length);
    });

    it("기다리는 동안 창으로 돌아오면 예약한 확인은 취소한다", async () => {
      stop = watchLogin(vi.fn(), check);
      await answer(0, "unknown");
      window.dispatchEvent(new Event("focus"));
      await answer(1, true);
      await vi.advanceTimersByTimeAsync(3_600_000);
      expect(pending).toHaveLength(2);
    });

    it("그만두면 예약한 확인도 취소한다", async () => {
      stop = watchLogin(vi.fn(), check);
      await answer(0, "unknown");
      stop();
      await vi.advanceTimersByTimeAsync(3_600_000);
      expect(pending).toHaveLength(1);
    });
  });
});
