#!/bin/bash
# macOS 설치 파일(.dmg) 안의 앱이 카메라·마이크를 쓸 수 있게 만들어졌는지 확인한다(#184).
# 설정 파일이 아니라 완성된 앱을 본다: 설정의 경로가 틀리거나 Tauri 의 합치는 방식이 바뀌면 설정만 봐서는 모른다.
# 하나라도 빠지면 앱은 멀쩡히 열리고 불 피우기만 안 되므로, 빌드에서 잡지 않으면 사용자가 먼저 알게 된다.
#
# 사용: scripts/check-macos-media.sh <설치 파일.dmg>   (macOS 전용: hdiutil·plutil·codesign·PlistBuddy)
set -euo pipefail

dmg="${1:?사용: check-macos-media.sh <설치 파일.dmg>}"
work="$(mktemp -d)"
mkdir "$work/dmg"
# 실패해도 설치 파일을 연 채로 두지 않는다
trap 'hdiutil detach "$work/dmg" -quiet || true; rm -rf "$work/entitlements.plist"; rmdir "$work/dmg" "$work" || true' EXIT
hdiutil attach "$dmg" -nobrowse -readonly -quiet -mountpoint "$work/dmg"

app="$(find "$work/dmg" -maxdepth 1 -name '*.app' | head -n 1)"
test -n "$app" || { echo "설치 파일 안에 .app 이 없습니다"; exit 1; }
failed=0

# 1) 권한 창에 보일 사용 설명. 없으면 웹뷰에 getUserMedia 가 생기지 않는다
for key in NSCameraUsageDescription NSMicrophoneUsageDescription; do
  if text="$(plutil -extract "$key" raw -o - "$app/Contents/Info.plist")" && [ -n "$text" ]; then
    echo "확인: $key = $text"
  else
    echo "없음: Info.plist 의 $key (src-tauri/Info.macos.plist)"; failed=1
  fi
done

# 2) 서명이 온전하고, 서명에 두 권한이 들어 있는지. hardened runtime 은 이 권한이 없으면 카메라·마이크를 막는다
codesign --verify --deep --strict "$app"
codesign -d --entitlements - --xml "$app" > "$work/entitlements.plist" 2>/dev/null
for key in com.apple.security.device.camera com.apple.security.device.audio-input; do
  # plutil -extract 는 키의 점을 경로로 읽으므로, 구분자가 콜론인 PlistBuddy 를 쓴다
  if [ "$(/usr/libexec/PlistBuddy -c "Print :$key" "$work/entitlements.plist" 2>/dev/null)" = true ]; then
    echo "확인: $key"
  else
    echo "없음: 서명의 $key (src-tauri/Entitlements.macos.plist)"; failed=1
  fi
done
exit "$failed"
