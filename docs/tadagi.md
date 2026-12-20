# 타닥이 모양을 바꿀 때

타닥이(마스코트, 뜻은 `GLOSSARY.md`)는 한 파일에서 불러 쓰지 않고 여러 곳에 복사되어 있습니다. 모양을 바꿀 때는 이 문서의 목록을 모두 따라 바꿉니다. 복사본이 늘거나 줄면 이 목록을 고칩니다.

## 1. SVG 원본 네 곳을 같은 모양으로 고친다

| 자리 | 파일 | 다른 점 |
| --- | --- | --- |
| 웹의 모든 타닥이(머리글 로고, 바닥글, 카드 화면 윗변, 홈 모닥불, 앱 받기 화면) | `src/main/resources/templates/fragments/layout.html`의 두 조각: `mascot`(바닥글·배지처럼 아주 작게 그리는 곳)과 `mascotFace`(큰 그림, 표정 `base`·`happy`·`wow`·`sleepy`·`sorry`) | 웹 화면은 이 두 조각을 `th:replace`로 불러 쓰므로 복사본이 아니다. 색은 `app.css`의 `.brand-mascot__*` 클래스가 토큰으로 칠한다 |
| 데스크톱 앱 머리글 로고 | `desktop/index.html` (`brand-mascot brand-mascot--face brand-mark`) | 웹 머리글과 같은 `mascotFace` 기본 표정(큰 판), 같은 `.brand-mascot__*` 클래스. 색은 `desktop/src/styles.css`가 웹 토큰으로 칠한다. `test/brand-logo.test.ts` 가 `art-data.ts` 의 `faceBase` 와 같은지 확인한다(그래서 `gen-art.mjs` 를 먼저 돌린다) |
| 데스크톱 앱 목록 장면(배지, 장작 위 타닥이, 별·숲·장작) | `desktop/src/art-data.ts` (자동 생성), `desktop/src/art.ts` | 웹 `mascot`·`mascotFace`(base, sleepy)와 `fragments/camp.html`을 옮긴 데이터. 손으로 고치지 않는다: 웹 그림을 바꾼 뒤 `desktop/` 에서 `node scripts/gen-art.mjs` 로 다시 만든다 |
| 앱 아이콘 원본 | `desktop/app-icon.svg` | 웹 `mascotFace` 기본 표정과 같은 큰 판. 밤하늘 타일, 별, 아래 불빛 위에 그린다. 아이콘 변환기가 CSS 변수와 OKLCH를 못 읽어 `tokens.css` 색을 16진수로 적었다 |
| iOS 앱 아이콘 원본 | `desktop/app-icon-ios.svg` | `app-icon.svg` 를 키워 1024 칸을 꽉 채운 판(둥근 모서리·투명 여백 없음). iOS 는 모서리를 스스로 깎고, App Store 는 투명한 아이콘을 거절한다(오류 90717) |
| 파비콘 | `src/main/resources/static/favicon.svg` | 작은 판, 투명 바탕. 색은 16진수(앱 아이콘과 같은 이유) |

얼굴 없는 **불꽃 아이콘**(목록의 "타는 중" 표시 등)은 타닥이가 아니므로 함께 바꾸지 않아도 됩니다.

## 2. 그림 파일을 다시 만든다

PNG·ICO 같은 그림 파일은 SVG를 고쳐도 저절로 바뀌지 않습니다. iOS 아이콘은 `desktop/app-icon-ios.svg`에서, 나머지는 `desktop/app-icon.svg`에서 만듭니다.

```bash
cd desktop
# src-tauri/icons/* (데스크톱 아이콘)를 다시 만든다. gen/apple 의 iOS 아이콘도 투명한 판으로 덮어쓰므로 바로 아래에서 다시 바꾼다
pnpm tauri icon app-icon.svg

# iOS 아이콘: 꽉 찬 판으로 만들어 옮긴 뒤 알파 채널을 없앤다.
# tauri icon 은 늘 RGBA PNG 로 써서, 그림이 불투명해도 App Store 가 거절한다(오류 90717)
rm -rf /tmp/tadak-icon && pnpm tauri icon app-icon-ios.svg -o /tmp/tadak-icon
cp /tmp/tadak-icon/ios/*.png src-tauri/gen/apple/Assets.xcassets/AppIcon.appiconset/
swift scripts/flatten-png.swift src-tauri/gen/apple/Assets.xcassets/AppIcon.appiconset/*.png
# 확인: 모두 "hasAlpha: no" 여야 한다
sips -g hasAlpha src-tauri/gen/apple/Assets.xcassets/AppIcon.appiconset/*.png | grep -c "hasAlpha: yes"

# 웹 파비콘 그림은 위 결과를 그대로 복사한 것이다(#49에서 같은 파일임을 확인)
cp src-tauri/icons/icon.ico ../src/main/resources/static/favicon.ico
cp src-tauri/icons/128x128@2x.png ../src/main/resources/static/apple-touch-icon.png
```

`pnpm tauri icon`이 저장소에 없던 폴더를 새로 만들면(예: `src-tauri/icons/android`) 커밋하지 않고 지웁니다. #49에서도 그렇게 했습니다.

## 3. 눈으로 확인한다

- 웹: 머리글 로고, 브라우저 탭 파비콘
- 데스크톱 앱: 머리글 로고, Dock·작업 표시줄 아이콘
- iPhone: 홈 화면 아이콘(앱을 지웠다 다시 설치해야 바뀌는 경우가 있음)
