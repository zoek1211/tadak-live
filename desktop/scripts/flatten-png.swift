// PNG 파일에서 알파 채널을 없애 불투명 RGB PNG 로 다시 쓰는 도구.
//
// 왜 필요한가: App Store 는 iOS 큰 앱 아이콘(1024px)에 알파 채널이 있으면 올리기를 거절한다(오류 90717).
// 그림이 다 불투명해도 PNG 에 알파 채널이 "있기만" 하면 거절되는데, `pnpm tauri icon` 은 언제나 RGBA 로 쓴다.
// Mac 에 기본으로 있는 CoreGraphics 만 써서, 따로 설치할 것 없이 iOS 빌드하는 Mac 에서 바로 돌아간다.
//
// 쓰는 법: swift scripts/flatten-png.swift <png 파일>...   (파일을 제자리에서 덮어쓴다)

import CoreGraphics
import Foundation
import ImageIO
import UniformTypeIdentifiers

/// 한 PNG 를 읽어 바탕색(투명한 곳에 깔 색) 위에 그린 뒤, 알파 없는 RGB PNG 로 같은 자리에 덮어쓴다.
func flatten(_ path: String) throws {
    let url = URL(fileURLWithPath: path)
    guard let source = CGImageSourceCreateWithURL(url as CFURL, nil),
          let image = CGImageSourceCreateImageAtIndex(source, 0, nil) else {
        throw NSError(domain: "flatten", code: 1, userInfo: [NSLocalizedDescriptionKey: "읽을 수 없음: \(path)"])
    }
    // noneSkipLast: 픽셀마다 4바이트를 쓰지만 마지막 바이트는 버린다 → 저장하면 알파 없는 RGB 가 된다.
    // (CGContext 는 24비트 RGB 를 직접 못 만들어서 이렇게 한다)
    guard let context = CGContext(
        data: nil, width: image.width, height: image.height,
        bitsPerComponent: 8, bytesPerRow: 0,
        space: CGColorSpace(name: CGColorSpace.sRGB)!,
        bitmapInfo: CGImageAlphaInfo.noneSkipLast.rawValue
    ) else {
        throw NSError(domain: "flatten", code: 2, userInfo: [NSLocalizedDescriptionKey: "그림판을 만들 수 없음"])
    }
    let rect = CGRect(x: 0, y: 0, width: image.width, height: image.height)
    // 혹시 남은 투명한 곳이 있으면 아이콘 밤하늘 윗색(#06060f)으로 메운다. 검정·흰색보다 눈에 덜 띈다
    context.setFillColor(CGColor(srgbRed: 6 / 255, green: 6 / 255, blue: 15 / 255, alpha: 1))
    context.fill(rect)
    context.draw(image, in: rect)

    guard let flat = context.makeImage(),
          let dest = CGImageDestinationCreateWithURL(url as CFURL, UTType.png.identifier as CFString, 1, nil) else {
        throw NSError(domain: "flatten", code: 3, userInfo: [NSLocalizedDescriptionKey: "쓸 수 없음: \(path)"])
    }
    CGImageDestinationAddImage(dest, flat, nil)
    guard CGImageDestinationFinalize(dest) else {
        throw NSError(domain: "flatten", code: 4, userInfo: [NSLocalizedDescriptionKey: "저장 실패: \(path)"])
    }
}

let paths = CommandLine.arguments.dropFirst()
if paths.isEmpty {
    FileHandle.standardError.write("쓰는 법: swift scripts/flatten-png.swift <png 파일>...\n".data(using: .utf8)!)
    exit(64)
}
for path in paths {
    do { try flatten(path) } catch {
        FileHandle.standardError.write("\(error.localizedDescription)\n".data(using: .utf8)!)
        exit(1)
    }
}
