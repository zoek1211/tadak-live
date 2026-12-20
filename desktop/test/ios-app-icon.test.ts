import { describe, expect, it } from "vitest";

/**
 * iOS 앱 아이콘 PNG 에 알파 채널이 없는지 본다(#153).
 *
 * App Store 는 큰 앱 아이콘에 알파 채널이 있으면 업로드를 거절한다(오류 90717). 그림이 불투명해도 채널이
 * "있기만" 하면 거절되고, `pnpm tauri icon` 은 늘 RGBA 로 쓰므로 `pnpm icons` 대신 `tauri icon` 만 돌리면
 * 다시 깨진다. 그걸 느린 업로드 단계가 아니라 CI 에서 잡으려는 테스트다.
 */

// ?inline: Vite 가 그림을 "data:image/png;base64,..." 글자로 넘겨 준다. 다른 테스트의 ?raw 처럼 Vite 로 읽어서
// node:fs(타입 정의 @types/node 가 이 프로젝트에 없다) 없이 바이트를 본다. ?raw 는 UTF-8 로 읽어 바이트가 깨진다
const icons = import.meta.glob<string>(
  "../src-tauri/gen/apple/Assets.xcassets/AppIcon.appiconset/*.png",
  { query: "?inline", import: "default", eager: true },
);

/** data URL 의 base64 부분을 바이트로 바꾼다 */
function bytesOf(dataUrl: string): Uint8Array {
  const bin = atob(dataUrl.slice(dataUrl.indexOf(",") + 1));
  return Uint8Array.from(bin, (c) => c.charCodeAt(0));
}

describe("iOS 앱 아이콘", () => {
  const files = Object.keys(icons);

  it("아이콘 PNG 가 있다", () => {
    // 경로가 틀려 하나도 못 읽으면 아래 검사가 아무것도 안 보고 통과해 버리므로 따로 막는다
    expect(files.length).toBeGreaterThan(0);
  });

  it.each(files)("%s 에 알파 채널이 없다", (file) => {
    const bytes = bytesOf(icons[file]);
    // PNG 는 8바이트 서명 뒤 첫 청크가 IHDR 이고, 그 안 색 형식(color type)이 파일 앞에서 25번째 바이트다.
    // 4(회색+알파)와 6(RGB+알파)이 알파 채널이 있는 형식이다
    expect(String.fromCharCode(...bytes.slice(12, 16))).toBe("IHDR");
    expect([4, 6]).not.toContain(bytes[25]);
  });
});
