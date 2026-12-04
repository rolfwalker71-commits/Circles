// Renders the launcher icon as a 1024 px PNG for the GitHub release.
// Mirrors res/drawable/ic_launcher_foreground.xml and the ic_background colour; keep them in sync.
//   swift scripts/make-icon.swift ../apk/icon.png
import AppKit

let size = 1024
let target = URL(fileURLWithPath: CommandLine.arguments.count > 1 ? CommandLine.arguments[1] : "icon.png")

func colour(_ hex: Int) -> CGColor {
    CGColor(
        srgbRed: CGFloat((hex >> 16) & 0xFF) / 255, green: CGFloat((hex >> 8) & 0xFF) / 255,
        blue: CGFloat(hex & 0xFF) / 255, alpha: 1)
}

let context = CGContext(
    data: nil, width: size, height: size, bitsPerComponent: 8, bytesPerRow: 0,
    space: CGColorSpace(name: CGColorSpace.sRGB)!, bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue)!

// Rounded square background, as a launcher would mask it.
context.addPath(CGPath(
    roundedRect: CGRect(x: 0, y: 0, width: size, height: size), cornerWidth: 224, cornerHeight: 224, transform: nil))
context.setFillColor(colour(0x1F6F5C))
context.fillPath()

// Launchers show the central 72 of the 108 units of an adaptive icon. Flip to the vector's y-down system.
let scale = CGFloat(size) / 72
context.translateBy(x: 0, y: CGFloat(size))
context.scaleBy(x: scale, y: -scale)
context.translateBy(x: -18, y: -18)

func circle(_ x: CGFloat, _ y: CGFloat, _ r: CGFloat) -> CGRect { CGRect(x: x - r, y: y - r, width: 2 * r, height: 2 * r) }

context.setStrokeColor(colour(0xFFFFFF))
context.setLineWidth(5)
context.strokeEllipse(in: circle(54, 54, 24))
context.setFillColor(colour(0xFFFFFF))
context.fillEllipse(in: circle(54, 54, 9))
context.setFillColor(colour(0xF4B942))
context.fillEllipse(in: circle(75, 41, 7))

let png = NSBitmapImageRep(cgImage: context.makeImage()!).representation(using: .png, properties: [:])!
try png.write(to: target)
print("Icon: \(target.path)")
