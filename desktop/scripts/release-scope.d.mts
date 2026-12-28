// release-scope.mjs 의 타입. 테스트(.ts)가 import 할 때 tsc 가 읽는다(이 프로젝트는 allowJs 를 켜지 않는다)

/** 릴리스할 이유가 되는 경로. desktop.yml 의 on.push.paths 와 같아야 한다. */
export const RELEASE_PATHS: string[];

/** 바뀐 파일 목록으로 앱 빌드(native)와 릴리스(release)를 할지 정한다. 모르는 이벤트면 예외를 던진다. */
export function decide(event: string, files: string[]): { native: boolean; release: boolean };
