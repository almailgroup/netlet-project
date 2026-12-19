import UIKit

/// A photo shrunk to the edge the server reads (`PHOTO_MAX_EDGE`) and sent
/// as a JPEG data address under the body ceiling (`MAX_PHOTO_CHARS`) —
/// enough to tell a kettle from a lamp.
enum PhotoShrinker {
    static func dataURL(_ image: UIImage) -> String? {
        let rules = ReferenceData.shared.rules.aiRules
        let edge = CGFloat(rules.photoMaxEdge)
        let scale = min(1, edge / max(image.size.width, image.size.height))
        let size = CGSize(width: (image.size.width * scale).rounded(), height: (image.size.height * scale).rounded())
        let format = UIGraphicsImageRendererFormat()
        format.scale = 1
        let small = UIGraphicsImageRenderer(size: size, format: format).image { _ in image.draw(in: CGRect(origin: .zero, size: size)) }
        for quality in [0.8, 0.65, 0.5, 0.35] {
            guard let data = small.jpegData(compressionQuality: quality) else { return nil }
            let url = "data:image/jpeg;base64," + data.base64EncodedString()
            if url.count <= rules.maxPhotoChars { return url }
        }
        return nil
    }

    /// `dataURL` off the main thread: drawing a phone's photo smaller and
    /// encoding it up to four times is a press that does not answer on it.
    static func dataURLOffMain(_ image: UIImage) async -> String? {
        await Task.detached(priority: .userInitiated) { dataURL(image) }.value
    }

    /// The same from a picture's bytes, decoded off the main thread too.
    static func dataURLOffMain(from data: Data) async -> String? {
        await Task.detached(priority: .userInitiated) {
            guard let image = UIImage(data: data) else { return nil }
            return dataURL(image)
        }.value
    }
}
