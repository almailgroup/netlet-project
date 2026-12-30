import { readdirSync, readFileSync } from "node:fs";
import path from "node:path";
import { describe, expect, it } from "vitest";

/* A view moved to a file of its own is a view somebody else was using. The
   filters' sheet became `FilterSheets.swift`, and `SheetClose`, a private view
   of the file it left, went with the old one — while the sort's sheet and the
   new filters both still drew it. Nothing on Linux compiles Swift, so the Mac
   would have been the first to say "cannot find 'SheetClose' in scope", two
   hours later and with that push's TestFlight build lost.

   So every type a Swift file makes or names (`Foo(…)`, `Foo {`, `Foo.bar`,
   `Foo<Bar>`) has to be declared where that file can see it — in its own
   target's folders, and not `private` to another file — or be one of Apple's.
   Apple's are told by their framework's prefix or by the list below: a new one
   is added there the first time the app uses it. */
const IOS = path.resolve(import.meta.dirname, "..");

/** What each folder's files can see: its own target's, and what is compiled into it. */
const SEES: Record<string, string[]> = {
  NetLet: ["NetLet", "NetLetShared"],
  NetLetShared: ["NetLetShared"],
  NetLetWidgets: ["NetLetWidgets", "NetLetShared"],
  NetLetTests: ["NetLetTests", "NetLet", "NetLetShared"],
  NetLetUITests: ["NetLetUITests"],
};

const APPLES_PREFIX = /^(?:AS|AV|BG|CA|CF|CG|CH|CI|CL|LA|MK|NS|PDF|SF|UI|URL|UT|WK|XC|Sec[A-Z]|ISO8601)/;

const APPLES = new Set(
  `AccessibilityNotification Activity ActivityAttributes ActivityAuthorizationInfo ActivityConfiguration ActivityContent
   AngularGradient RadialGradient Annotation Any AnyObject AnyTransition AnyView App AppStorage AreaMark Array AsyncImage AsyncStream
   AsyncThrowingStream AttributeContainer AttributedString AxisGridLine AxisMarks AxisValueLabel BarMark Bindable Binding
   Bool Bundle Button ButtonRole ButtonStyle ByteCountFormatter CachedURLResponse Calendar CancellationError Canvas Capsule
   CaseIterable Character CharacterSet Chart CheckedContinuation Circle ClosedRange CodingKey Color ColorScheme Comparable
   ContinuousClock CoreImage CubicKeyframe CustomStringConvertible Data DataScannerViewController
   DataScannerViewControllerDelegate Date DateComponents DateFormatter DatePicker Decodable Decoder DecodingError
   Dictionary DispatchQueue DispatchWorkItem OperationQueue Divider Double DynamicIsland DynamicIslandExpandedRegion Ellipse EmptyView
   Encodable Encoder Environment EnvironmentKey EnvironmentValues Equatable Error FileManager FileRepresentation FillStyle
   Float FocusState Font ForEach Form GeometryReader Glass GlassEffectContainer GraphicsContext Grid GridItem GridRow Group
   HStack HTTPCookie HTTPCookieStorage HTTPURLResponse Hashable Identifiable Image ImageRenderer Int Int32 Int64
   JSONDecoder JSONEncoder JSONSerialization KeyframeTimeline KeyframeTrack Keyframes KeyframesBuilder Label Layout
   LayoutDirection LazyHStack LazyVGrid LazyVStack LineMark LinearGradient LinearKeyframe Link List Locale
   LongPressGesture MainActor Map MapCompass MapReader Menu MoveKeyframe Namespace NavigationLink NavigationPath
   NavigationStack NotificationCenter NumberFormatter ObjectIdentifier OpenURLAction Optional P256 Path PhotosPicker Picker PointMark
   PrimitiveButtonStyle ProcessInfo ProgressView ProposedViewSize Range Rectangle Result RoundedRectangle RuleMark RunLoop
   SHA256 Scene ScrollView ScrollViewReader Section SecureField Self Sendable SentTransferredFile Sequence Set Shape
   ShareLink SharePreview Spacer SpringKeyframe State StaticConfiguration Stepper String StrokeStyle Substring Swift
   SwiftUI SystemRandomNumberGenerator TabView TapGesture Task Text TextField Thread TimeInterval TimeZone Timeline
   TimelineEntry TimelineProvider TimelineView Toggle ToggleStyle ToolbarItem ToolbarItemGroup Transaction
   TransferRepresentation Transferable UInt32 UInt64 UInt8 UUID UnevenRoundedRectangle Unicode UnitPoint Unmanaged
   UnsafeMutableRawPointer UserAnnotation UserDefaults VStack VideoPlayer View ViewBuilder ViewModifier ViewThatFits Void
   Widget WidgetBundle WidgetCenter WidgetConfiguration WindowGroup WritableKeyPath ZStack`.split(/\s+/),
);

type Source = { folder: string; file: string; text: string };

function swiftSources(folder: string, dir = path.join(IOS, folder)): Source[] {
  return readdirSync(dir, { withFileTypes: true }).flatMap((entry) => {
    const full = path.join(dir, entry.name);
    if (entry.isDirectory()) return entry.name.startsWith(".") ? [] : swiftSources(folder, full);
    return entry.name.endsWith(".swift") ? [{ folder, file: path.relative(IOS, full), text: codeOnly(readFileSync(full, "utf-8")) }] : [];
  });
}

/** Comments and string literals out, keeping the line each thing is on. */
function codeOnly(text: string): string {
  const lines = (found: string) => "\n".repeat(found.split("\n").length - 1);
  return text
    .replace(/#?"""[\s\S]*?"""#?/g, lines)
    .replace(/\/\*[\s\S]*?\*\//g, lines)
    .replace(/#"[^\n]*?"#/g, '""')
    .replace(/"(?:[^"\\\n]|\\.)*"/g, '""')
    .replace(/\/\/.*$/gm, "");
}

const DECLARES = /^([^\S\n]*)([^\n]*?)\b(?:struct|class|enum|protocol|actor|typealias|associatedtype)\s+([A-Z]\w*)/gm;

/** Every type a set of files declares, and which of them are one file's alone. */
export function declared(sources: { file: string; text: string }[]) {
  const open = new Set<string>();
  const own = new Map<string, Set<string>>();
  for (const { file, text } of sources) {
    const here = new Set<string>();
    for (const [, indent, before, name] of text.matchAll(DECLARES)) {
      here.add(name);
      if (indent !== "" || !/\b(?:private|fileprivate)\b/.test(before)) open.add(name);
    }
    // A generic's own names: `struct Card<Content: View>`, `func section<Body>(…)`.
    for (const [, name] of text.matchAll(/[<,]\s*([A-Z]\w*)\s*(?=[:,>])/g)) here.add(name);
    own.set(file, here);
  }
  return { open, own };
}

/** The types a file names that nothing it can see declares. */
export function unknownTypes(source: { file: string; text: string }, seen: ReturnType<typeof declared>): string[] {
  const here = seen.own.get(source.file) ?? new Set<string>();
  return source.text.split("\n").flatMap((line, index) =>
    [...line.matchAll(/(?<![\w.])([A-Z]\w*)\s*(?=[({.<])/g)]
      .map(([, name]) => name)
      .filter((name) => !here.has(name) && !seen.open.has(name) && !APPLES.has(name) && !APPLES_PREFIX.test(name))
      .map((name) => `${source.file}:${index + 1} ${name}`),
  );
}

describe("the types the app's Swift names", () => {
  it("reads a private view as its own file's", () => {
    const files = [
      { file: "Sheets.swift", text: codeOnly('private struct SheetClose: View {\n  var body: some View { Text("Close(now)") }\n}\nstruct Sort: View { var body: some View { SheetClose() } }') },
      { file: "Filters.swift", text: codeOnly("// Gone(1)\nstruct Filters<Rows: View>: View { let rows: Rows; var body: some View { SheetClose() } }") },
    ];
    const seen = declared(files);
    expect(unknownTypes(files[0], seen)).toEqual([]);
    expect(unknownTypes(files[1], seen)).toEqual(["Filters.swift:2 SheetClose"]);
  });

  it("are declared where the file can see them, or Apple's", () => {
    const folders = Object.fromEntries(Object.keys(SEES).map((folder) => [folder, swiftSources(folder)]));
    let read = 0;
    const missing = Object.entries(SEES).flatMap(([folder, sees]) => {
      const seen = declared(sees.flatMap((name) => folders[name]));
      return folders[folder].flatMap((source) => {
        read += 1;
        return unknownTypes(source, seen);
      });
    });
    expect(read).toBeGreaterThan(250);
    expect(missing).toEqual([]);
  });
});
