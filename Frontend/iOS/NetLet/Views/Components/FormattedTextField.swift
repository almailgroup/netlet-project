import SwiftUI
import UIKit

/// A box that shows what is typed the way it is written, as each key is
/// typed: a card's number in its groups, an expiry with its slash, a security
/// code held to its length. SwiftUI's own `TextField` keeps what the keyboard
/// put there for as long as it has focus, whatever its binding hands back —
/// iOS run 49664520875 typed a Visa into a box bound through
/// `CardNumber.formatted` and read "4242424242424242" from it, the card's
/// face drawing the groups beside it. A UIKit field whose delegate writes the
/// text itself is the box that shows them.
struct FormattedTextField: UIViewRepresentable {
    let placeholder: String
    @Binding var text: String
    /// What the box shows for what was typed. Asked again of its own answer,
    /// it answers the same.
    let format: (String) -> String
    var keyboard: UIKeyboardType = .numberPad
    var content: UITextContentType?
    /// The body text when nil, following the reader's text size.
    var font: UIFont?
    var leftToRight = true
    var label: String?
    var identifier: String?

    func makeCoordinator() -> Coordinator { Coordinator(self) }

    func makeUIView(context: Context) -> UITextField {
        let field = UITextField()
        field.delegate = context.coordinator
        field.autocorrectionType = .no
        field.spellCheckingType = .no
        field.autocapitalizationType = .none
        field.smartDashesType = .no
        field.smartQuotesType = .no
        field.smartInsertDeleteType = .no
        field.textColor = .label
        field.setContentHuggingPriority(.defaultLow, for: .horizontal)
        field.setContentCompressionResistancePriority(.defaultLow, for: .horizontal)
        field.setContentHuggingPriority(.required, for: .vertical)
        return field
    }

    func updateUIView(_ field: UITextField, context: Context) {
        context.coordinator.parent = self
        field.placeholder = placeholder
        field.keyboardType = keyboard
        field.textContentType = content
        if let font {
            field.font = font
            field.adjustsFontForContentSizeCategory = false
        } else {
            field.font = UIFont.preferredFont(forTextStyle: .body)
            field.adjustsFontForContentSizeCategory = true
        }
        field.semanticContentAttribute = leftToRight ? .forceLeftToRight : .unspecified
        field.textAlignment = leftToRight ? .left : .natural
        if let label { field.accessibilityLabel = label }
        if let identifier { field.accessibilityIdentifier = identifier }
        let shown = format(text)
        if field.text != shown { field.text = shown }
    }

    @MainActor
    final class Coordinator: NSObject, UITextFieldDelegate {
        var parent: FormattedTextField

        init(_ parent: FormattedTextField) {
            self.parent = parent
        }

        func textField(_ field: UITextField, shouldChangeCharactersIn range: NSRange, replacementString string: String) -> Bool {
            let edit = FormattedEdit.apply(field.text ?? "", range: range, replacement: string, format: parent.format)
            field.text = edit.text
            if let place = field.position(from: field.beginningOfDocument, offset: edit.caret) {
                field.selectedTextRange = field.textRange(from: place, to: place)
            }
            parent.text = edit.text
            return false
        }

        func textFieldShouldReturn(_ field: UITextField) -> Bool {
            field.resignFirstResponder()
            return true
        }
    }
}

/// One key on a formatted box: what it holds after, and where the caret goes,
/// in UTF-16 units as UIKit counts them. Pure, so it is tested off a phone.
enum FormattedEdit {
    static func apply(_ old: String, range: NSRange, replacement: String, format: (String) -> String) -> (text: String, caret: Int) {
        let ns = old as NSString
        guard range.location != NSNotFound, range.location + range.length <= ns.length else { return (old, ns.length) }
        var range = range
        // A backspace over a space or a slash alone takes the digit before it
        // too, or the box would put the separator straight back.
        if replacement.isEmpty, range.length > 0, !ns.substring(with: range).contains(where: kept) {
            var start = range.location
            while start > 0 {
                start -= 1
                if ns.substring(with: NSRange(location: start, length: 1)).contains(where: kept) { break }
            }
            range = NSRange(location: start, length: range.location + range.length - start)
        }
        let proposed = ns.replacingCharacters(in: range, with: replacement)
        let shown = format(proposed)
        let caretInProposed = range.location + (replacement as NSString).length
        // Typed at the end, the caret stays at the end, whatever the format added.
        if caretInProposed >= (proposed as NSString).length { return (shown, (shown as NSString).length) }
        // Elsewhere it stays after the same number of digits.
        let before = (proposed as NSString).substring(to: caretInProposed).filter(kept).count
        var counted = 0
        var offset = 0
        for character in shown {
            if counted == before { break }
            if kept(character) { counted += 1 }
            offset += character.utf16.count
        }
        return (shown, offset)
    }

    static func kept(_ character: Character) -> Bool {
        character.isNumber || character.isLetter
    }
}
