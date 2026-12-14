import XCTest

extension XCUIApplication {
    /// What the app noted under `-NetLetUITest` (`ScrollTrace`: scrolls, the
    /// main thread held, how long each sound took to make ready), in the
    /// pieces it hands over — for a failure's message, so a launch that stood
    /// still says what it was doing.
    var noted: String {
        var whole = ""
        for index in 0..<8 {
            let name = index == 0 ? "scroll-trace" : "scroll-trace-\(index)"
            let piece = descendants(matching: .any).matching(identifier: name).firstMatch
            guard let value = (try? piece.snapshot())?.value as? String, !value.isEmpty else { break }
            whole += value
        }
        return whole.isEmpty ? "no trace" : whole
    }
}
