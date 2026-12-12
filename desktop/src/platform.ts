/**
 * 앱이 도는 플랫폼 판단. 플랫폼에 따라 동작을 가르는 코드는 이 파일의 값만 본다(navigator.userAgent 를 직접 보지 않는다).
 * 값은 tauri-plugin-os 가 알려 준다.
 */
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
