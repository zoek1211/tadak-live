import { defineConfig } from "vite";
// @ts-expect-error type error without @types/node package
import process from "node:process";
const host = process.env.TAURI_DEV_HOST;

// https://vite.dev/config/
export default defineConfig(() => ({

  // Vite options tailored for Tauri development and only applied in `tauri dev` or `tauri build`
  //
  // 1. prevent Vite from obscuring rust errors
  clearScreen: false,
  // 2. tauri expects a fixed port, fail if that port is not available
  server: {
    port: 1420,
    strictPort: true,
    host: host || false,
    hmr: host
      ? {
          protocol: "ws",
          host,
          port: 1421,
        }
      : undefined,
    watch: {
      // 3. tell Vite to ignore watching `src-tauri`
      ignored: ["**/src-tauri/**"],
    },
  },
  build: {
    // 앱은 웹 tokens.css 의 oklch() 색을 그대로 불러온다(styles.css). oklch 는 Safari/WebKit 15.4 부터라
    // 최소 지원 버전(iOS 15.0, macOS 11 의 WKWebView)에서는 색이 통째로 빠진다. CSS 목표를 safari14 로 두면
    // 빌드가 oklch 를 16진수/rgb 로 바꿔 쓴다(Vite 의 CSS 압축기 Lightning CSS 가 한다). 웹 사이트는 이 변환을 거치지 않는다
    cssTarget: ["safari14"],
  },
}));
