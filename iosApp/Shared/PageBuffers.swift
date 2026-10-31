import CoreGraphics
import Foundation
import Shared

/// Page images as the shared Kotlin code takes them: 32-bit words, 0xAARRGGBB in the machine's
/// byte order (BGRA bytes), and back to images.
enum PageBuffers {
    private static let info = CGImageAlphaInfo.premultipliedFirst.rawValue | CGBitmapInfo.byteOrder32Little.rawValue

    static func pixels(of image: CGImage) -> Data? {
        let w = image.width, h = image.height
        var data = Data(count: w * h * 4)
        let drawn = data.withUnsafeMutableBytes { raw -> Bool in
            guard let context = CGContext(
                data: raw.baseAddress, width: w, height: h, bitsPerComponent: 8, bytesPerRow: w * 4,
                space: CGColorSpace(name: CGColorSpace.sRGB)!, bitmapInfo: info
            ) else { return false }
            context.draw(image, in: CGRect(x: 0, y: 0, width: w, height: h))
            return true
        }
        return drawn ? data : nil
    }

    static func image(from data: Data, width: Int, height: Int) -> CGImage? {
        guard let provider = CGDataProvider(data: data as CFData) else { return nil }
        return CGImage(
            width: width, height: height, bitsPerComponent: 8, bitsPerPixel: 32, bytesPerRow: width * 4,
            space: CGColorSpace(name: CGColorSpace.sRGB)!, bitmapInfo: CGBitmapInfo(rawValue: info),
            provider: provider, decode: nil, shouldInterpolate: true, intent: .defaultIntent
        )
    }
}

/// A page laid out for a taller box ([PageLayout] in the shared code): the image, its height in
/// glyph units, and how far each line moved.
struct LaidImage {
    let image: CGImage
    let unitsHigh: CGFloat
    let shifts: LineShifts

    /// Lay [image] out to the shape of a box [aspect] (width / height) wide; nil to keep it as printed.
    /// Page images aren't all the frame's shape (most are 2360×3764): each is shown stretched to the
    /// glyph frame, so pixels and glyph units are converted on each axis separately.
    static func make(_ image: CGImage, boxes: [GlyphBox], aspect: CGFloat) -> LaidImage? {
        let pixelsPerUnit = CGFloat(image.height) / CGFloat(GlyphBox.companion.REF_HEIGHT)
        let target = Int((CGFloat(GlyphBox.companion.REF_WIDTH) / aspect * pixelsPerUnit).rounded(.down))
        guard target > image.height + 8, let pixels = PageBuffers.pixels(of: image),
              let laid = PagePixels.shared.layOut(
                  data: pixels, width: Int32(image.width), height: Int32(image.height),
                  boxes: boxes, targetHeight: Int32(target)),
              let cg = PageBuffers.image(from: laid.data, width: image.width, height: Int(laid.height))
        else { return nil }
        return LaidImage(image: cg, unitsHigh: CGFloat(laid.height) / pixelsPerUnit, shifts: laid.shifts)
    }
}
