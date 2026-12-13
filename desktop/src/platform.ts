/**
 * 앱이 도는 플랫폼 판단. 플랫폼에 따라 동작을 가르는 코드는 이 파일의 값만 본다(navigator.userAgent 로 판단하지 않는다).
 * 값은 tauri-plugin-os 가 알려 준다. 모바일 웹뷰 UA 에 앱 표시를 붙이는 일(applyAppUserAgent)도 여기 있다.
 */
import { invoke } from "@tauri-apps/api/core";
import { platform } from "@tauri-apps/plugin-os";

/** 앱이 도는 플랫폼. 모바일 두 가지 말고는 모두 데스크톱으로 본다(알 수 없는 값 포함). */
export type Platform = "desktop" | "ios" | "android";

/** tauri-plugin-os 의 platform() 값을 Platform 으로 줄인다. 모르는 값은 데스크톱: 지금까지의 동작(새 창)이 안전한 기본값이다. */
export function toPlatform(osName: string): Platform {
  if (osName === "ios" || osName === "android") return osName;
  return "desktop";
}

/** 지금 플랫폼. Tauri 밖(브라우저 `pnpm dev`, jsdom 테스트)에서는 플러그인 값이 없어 platform() 이 던지므로 데스크톱으로 본다. */
export function currentPlatform(): Platform {
  try {
    return toPlatform(platform());
  } catch {
    return "desktop";
  }
}

/** Tauri 명령을 부르는 함수 모양. 테스트가 가짜를 넣을 수 있게 invoke 를 직접 쓰지 않고 받는다. */
export type InvokeFn = (cmd: string, args: Record<string, unknown>) => Promise<unknown>;

/**
 * 모바일 웹뷰 User-Agent 끝에 앱 표시(`TadakLiveApp (ios)` 등)를 붙인다(#110). 서버(#58)가 이 표시로 앱 화면을 알아본다.
 * 기본 UA 는 웹뷰만 알아서 여기서 넘기고, 표시를 고르고 붙이는 일은 Rust 명령(set_app_user_agent)이 한다.
 * 데스크톱·브라우저에서는 부르지 않는다: 그쪽에는 명령이 없고 표시도 필요 없다.
 */
export async function applyAppUserAgent(
  where: Platform = currentPlatform(),
  baseUserAgent: string = navigator.userAgent,
  call: InvokeFn = invoke,
): Promise<void> {
  if (where === "desktop") return;
  // Rust 인자 base_user_agent 는 JS 에서 camelCase 로 넘긴다(Tauri 규칙)
  await call("set_app_user_agent", { baseUserAgent });
}
