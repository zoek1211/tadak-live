import { defineConfig } from "vitest/config";

/** 앱 단위 테스트 설정. vite.config.ts 대신 이 파일을 쓴다(둘 다 있으면 Vitest 는 이쪽만 읽는다). */
export default defineConfig({
  server: {
    fs: {
      // Vite 는 기본으로 desktop/ 밖 파일을 읽지 못하게 막는다. 웹 파일을 글자로 읽어 사본과 비교하는 테스트가 쓰는
      // 폴더만 더 연다(저장소 루트 전체는 열지 않는다): test/native-colors.test.ts 는 tokens.css,
      // test/app-icon-limbs.test.ts 는 타닥이 조각(fragments/layout.html)을, test/member-page-guard.test.ts 는 같은 파일의 회원 화면 가리개를 읽는다,
      // test/release-scope.test.ts 는 desktop.yml 을, test/live-leave-confirm.test.ts·live-comments.test.ts 는 불 피우기 화면(live/new.html)을,
      // test/upload-progress.test.ts 는 다시 보기 올리기 화면(broadcasts/new.html)을 읽는다
      allow: [".", "../.github/workflows", "../src/main/resources/static/css", "../src/main/resources/templates/fragments", "../src/main/resources/templates/live", "../src/main/resources/templates/broadcasts"],
    },
  },
  test: {
    environment: "jsdom",
    include: ["test/**/*.test.ts"],
    // Vitest 는 속도 때문에 CSS 파일을 빈 문자열로 바꿔 불러온다(?raw 여도). tokens.css 만 실제 내용을 읽게 한다
    css: { include: [/tokens\.css/] },
  },
});
