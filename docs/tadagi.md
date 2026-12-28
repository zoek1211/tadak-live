# 타닥이 모양을 바꿀 때

타닥이(마스코트, 뜻은 `GLOSSARY.md`)는 한 파일에서 불러 쓰지 않고 여러 곳에 복사되어 있습니다. 모양을 바꿀 때는 이 문서의 목록을 모두 따라 바꿉니다. 복사본이 늘거나 줄면 이 목록을 고칩니다.

## 1. SVG 원본 네 곳을 같은 모양으로 고친다

| 자리 | 파일 | 다른 점 |
| --- | --- | --- |
| 웹의 모든 타닥이(머리글 로고, 바닥글, "타는 중" 배지, 카드 화면 윗변, 홈 모닥불, 앱 받기 화면) | `src/main/resources/templates/fragments/layout.html`의 `mascotFace` 조각 하나(표정 `base`·`happy`·`wow`·`sleepy`·`sorry`). 팔다리는 같은 파일의 `mascotPose`(자세 `a` 서 있기·`b` 인사)와 `fragments/camp.html`의 `sitLimbs`(장작에 앉기)가 `mascotFace` 둘레에 덧그린다 | 웹 화면은 이 조각을 `th:replace`로 불러 쓰므로 복사본이 아니다. 호박색 배지 위에서는 몸만 어두운 빨강(`--color-flame-badge`)으로 칠한다. 색은 `app.css`의 `.brand-mascot__*` 클래스가 토큰으로 칠한다 |
| 데스크톱 앱 머리글 로고 | `desktop/index.html` (`brand-mascot brand-mascot--face brand-mark`) | 웹 머리글과 같은 `mascotFace` 기본 표정(큰 판), 같은 `.brand-mascot__*` 클래스. 색은 `desktop/src/styles.css`가 웹 토큰으로 칠한다. `test/brand-logo.test.ts` 가 `art-data.ts` 의 `faceBase` 와 같은지 확인한다(그래서 `gen-art.mjs` 를 먼저 돌린다) |
| 데스크톱 앱 목록 장면(배지, 장작 위 타닥이, 별·숲·장작) | `desktop/src/art-data.ts` (자동 생성), `desktop/src/art.ts` | 웹 `mascotFace`(base, sleepy)와 `fragments/camp.html`을 옮긴 데이터. 손으로 고치지 않는다: 웹 그림을 바꾼 뒤 `desktop/` 에서 `node scripts/gen-art.mjs` 로 다시 만든다 |
| 앱 아이콘 원본 | `desktop/app-icon.svg` | 웹 `mascotPose(.., 'base', 'a')`(팔다리 달린 기본 표정)와 같은 모양. 밤하늘 타일, 별, 아래 불빛 위에 그린다. 아이콘 변환기가 CSS 변수와 OKLCH를 못 읽어 `tokens.css` 색을 16진수로 적었다 |
| 파비콘 | `src/main/resources/static/favicon.svg` | 16px 탭 아이콘이라 속불·얼굴 없이 몸·눈·볼만 그린 단순한 판(웹 조각과 다른 유일한 모양), 투명 바탕. 색은 16진수(앱 아이콘과 같은 이유) |

## 팔다리(자세)가 쓰이는 자리

팔다리는 큰 자리에만 답니다. 머리글 로고·바닥글·"타는 중" 배지·파비콘처럼 36px 아래 작은 자리는 몸만 둡니다(#164).

| 자세 | 그리는 곳 | 쓰는 자리 |
| --- | --- | --- |
| `a` 서 있기 | `mascotPose(.., 'a')` | 앱 받기 "왜 경고가 뜨나요?"(`sorry`), 앱 아이콘 |
| `b` 인사 | `mascotPose(.., 'b')` | 로그인(`base`), 회원가입(`happy`) |
| `c` 장작에 앉기 | `mascotFace` + `camp :: sitLimbs`(장작보다 나중에) | 홈 모닥불(`base`, `sleepy`), 앱 받기 모닥불(`wow`) |

팔다리 좌표를 바꾸면 `mascotPose`, `sitLimbs`, `desktop/app-icon.svg` 세 곳을 함께 고칩니다. 데스크톱 앱 목록 장면(`art-data.ts`)은 아직 팔다리 없이 몸만 옮겨 씁니다.

얼굴 없는 **불꽃 아이콘**(목록의 "타는 중" 표시 등)은 타닥이가 아니므로 함께 바꾸지 않아도 됩니다.

## 2. 그림 파일을 다시 만든다

PNG·ICO 같은 그림 파일은 SVG를 고쳐도 저절로 바뀌지 않습니다. 모두 `desktop/app-icon.svg` 하나에서 만듭니다.

```bash
cd desktop
# src-tauri/icons/* (데스크톱 아이콘)와 gen/ 안의 iOS·Android 아이콘을 다시 만든다.
# iOS 아이콘은 꽉 찬 판(둥근 모서리·투명 여백 없음)으로 바꾸고 알파 채널을 없앤다(scripts/make-icons.mjs).
# `pnpm tauri icon` 만 돌리면 iOS 아이콘이 투명한 판으로 돌아가 App Store 가 거절한다(오류 90717).
# 그러면 test/ios-app-icon.test.ts 가 CI 에서 실패한다
pnpm icons

# 웹 파비콘 그림은 위 결과를 그대로 복사한 것이다(#49에서 같은 파일임을 확인)
cp src-tauri/icons/icon.ico ../src/main/resources/static/favicon.ico
cp src-tauri/icons/128x128@2x.png ../src/main/resources/static/apple-touch-icon.png
```

`pnpm icons`가 저장소에 없던 폴더를 새로 만들면(예: `src-tauri/icons/android`) 커밋하지 않고 지웁니다. #49에서도 그렇게 했습니다.

## 3. 눈으로 확인한다

- 웹: 머리글 로고, 브라우저 탭 파비콘
- 데스크톱 앱: 머리글 로고, Dock·작업 표시줄 아이콘
- iPhone: 홈 화면 아이콘(앱을 지웠다 다시 설치해야 바뀌는 경우가 있음)
