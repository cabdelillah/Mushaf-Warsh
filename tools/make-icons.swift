// Renders the Mushaf app icon for Apple platforms.
//
//   swift tools/make-icons.swift
//
// Writes iosApp/Shared/Assets.xcassets/AppIcon.appiconset/{ios-1024,mac-1024}.png; the smaller macOS
// sizes are scaled from mac-1024 with `sips` (see the end of this file's output). The emblem uses the
// same 108-unit coordinates as Android's adaptive icon (androidApp/.../ic_launcher_foreground.xml),
// so both platforms show the identical design: a gold eight-pointed star (rubʿ al-ḥizb ۞) with an
// open muṣḥaf in a medallion at its centre, on deep green.

import AppKit
import ImageIO
import SwiftUI

let gold = Color(red: 0.851, green: 0.706, blue: 0.353)          // #D9B45A
let greenLight = Color(red: 0.059, green: 0.361, blue: 0.271)    // #0F5C45
let greenDark = Color(red: 0.031, green: 0.216, blue: 0.165)     // #08372A

/// The emblem, drawn in 108-unit icon coordinates centred on (54, 54), scaled by `s` around `c`.
func drawEmblem(_ ctx: inout GraphicsContext, center c: CGPoint, scale s: CGFloat) {
    func p(_ x: CGFloat, _ y: CGFloat) -> CGPoint { CGPoint(x: c.x + (x - 54) * s, y: c.y + (y - 54) * s) }

    // Eight-pointed star: two squares, one turned 45°, wound the same way so they fill as one.
    var star = Path()
    star.addLines([p(32, 32), p(76, 32), p(76, 76), p(32, 76)])
    star.closeSubpath()
    star.addLines([p(54, 22.9), p(85.1, 54), p(54, 85.1), p(22.9, 54)])
    star.closeSubpath()
    ctx.fill(star, with: .color(gold))

    // Medallion with a gold rim.
    let r = 15 * s
    let medallion = Path(ellipseIn: CGRect(x: c.x - r, y: c.y - r, width: 2 * r, height: 2 * r))
    ctx.fill(medallion, with: .color(greenLight))
    ctx.stroke(medallion, with: .color(gold), lineWidth: 1.2 * s)

    // Open muṣḥaf: two pages either side of the spine.
    var book = Path()
    book.move(to: p(53, 48))
    book.addCurve(to: p(42, 47.5), control1: p(49, 46), control2: p(45, 46))
    book.addLine(to: p(42, 61))
    book.addCurve(to: p(53, 61.5), control1: p(45, 59.5), control2: p(49, 59.5))
    book.closeSubpath()
    book.move(to: p(55, 48))
    book.addCurve(to: p(66, 47.5), control1: p(59, 46), control2: p(63, 46))
    book.addLine(to: p(66, 61))
    book.addCurve(to: p(55, 61.5), control1: p(63, 59.5), control2: p(59, 59.5))
    book.closeSubpath()
    ctx.fill(book, with: .color(gold))
}

/// iOS: full-bleed square — the system applies the rounded mask.
let iosIcon = Canvas { ctx, size in
    ctx.fill(Path(CGRect(origin: .zero, size: size)),
             with: .linearGradient(Gradient(colors: [greenLight, greenDark]),
                                   startPoint: CGPoint(x: size.width / 2, y: 0),
                                   endPoint: CGPoint(x: size.width / 2, y: size.height)))
    drawEmblem(&ctx, center: CGPoint(x: size.width / 2, y: size.height / 2), scale: 10.4)
}
.frame(width: 1024, height: 1024)

/// macOS: the standard rounded-square body (824 of 1024) with a fine gold rule inside its edge.
let macIcon = Canvas { ctx, size in
    let body = CGRect(x: 100, y: 100, width: 824, height: 824)
    var shadowed = ctx
    shadowed.addFilter(.shadow(color: .black.opacity(0.35), radius: 18, x: 0, y: 10))
    shadowed.fill(Path(roundedRect: body, cornerRadius: 185, style: .continuous),
                  with: .linearGradient(Gradient(colors: [greenLight, greenDark]),
                                        startPoint: CGPoint(x: 512, y: 100), endPoint: CGPoint(x: 512, y: 924)))
    ctx.stroke(Path(roundedRect: body.insetBy(dx: 22, dy: 22), cornerRadius: 165, style: .continuous),
               with: .color(gold.opacity(0.55)), lineWidth: 6)
    drawEmblem(&ctx, center: CGPoint(x: 512, y: 512), scale: 8.6)
}
.frame(width: 1024, height: 1024)

@MainActor
func render(_ view: some View, to path: String) {
    let renderer = ImageRenderer(content: view)
    renderer.scale = 1
    guard let image = renderer.cgImage,
          let dest = CGImageDestinationCreateWithURL(URL(fileURLWithPath: path) as CFURL,
                                                     "public.png" as CFString, 1, nil)
    else { fatalError("could not render \(path)") }
    CGImageDestinationAddImage(dest, image, nil)
    CGImageDestinationFinalize(dest)
    print("wrote \(path)")
}

let out = "iosApp/Shared/Assets.xcassets/AppIcon.appiconset"
try? FileManager.default.createDirectory(atPath: out, withIntermediateDirectories: true)
MainActor.assumeIsolated {
    render(iosIcon, to: "\(out)/ios-1024.png")
    render(macIcon, to: "\(out)/mac-1024.png")
}
