import { describe, expect, it } from "vitest";
import { APP_FOLDERS, codeOnly, swiftSources } from "./swiftSource";

/* A main-actor enum called from a type that is not on the main actor:

       enum AutoWording {
           static func slot(_ when: Date, language: Language) -> String {
               OrderWording.isolated(…)   // OrderWording is @MainActor
           }
       }

   "call to main actor-isolated static method 'isolated' in a synchronous
   nonisolated context" — an error in the Swift 5 mode the app builds in, so
   the iOS run for Auto purchase (48158432182) built nothing and that push
   reached no phone. No Swift compiler runs where this repository is edited,
   so this reads for the shape: a call into an enum marked `@MainActor` from
   a member of a top-level `enum` or `struct` that is neither marked
   `@MainActor` itself nor a view (SwiftUI's views, styles and modifiers run
   on the main actor), from a member not marked `@MainActor` either. */

/** Enums the app marks `@MainActor`, whose statics only main-actor code may call. */
export function mainActorEnums(texts: string[]): Set<string> {
  const names = new Set<string>();
  for (const text of texts) {
    for (const match of codeOnly(text).matchAll(/@MainActor\s+(?:(?:public|internal|fileprivate|private)\s+)?enum\s+([A-Za-z_]\w*)/g)) names.add(match[1]);
  }
  return names;
}

const MAIN_ACTOR_PROTOCOLS = /\b(View|ViewModifier|ButtonStyle|PrimitiveButtonStyle|LabelStyle|ToggleStyle|ToolbarContent|Scene|App)\b/;

type Scope = { depth: number; mainActor: boolean };

/** Each call into one of `enums` from a place that is not on the main actor, as "line: Name". */
export function offActorCalls(text: string, enums: Set<string>): string[] {
  if (enums.size === 0) return [];
  const lines = codeOnly(text).split("\n");
  const call = new RegExp(`\\b(${[...enums].join("|")})\\.\\w`);
  const found: string[] = [];
  let depth = 0;
  let pendingAttribute = false;
  let top: Scope | null = null;
  let member: Scope | null = null;
  lines.forEach((line, index) => {
    const trimmed = line.trim();
    const attributed = pendingAttribute || /@MainActor\b/.test(trimmed);
    if (depth === 0) {
      const declared = /^(?:@\w+(?:\([^)]*\))?\s+)*(?:(?:public|internal|fileprivate|private|final|indirect)\s+)*(enum|struct|class|actor|extension|protocol)\s+[A-Za-z_]/.exec(trimmed);
      if (declared) {
        /* Only a plain enum or struct is taken as off the main actor: a class
           or extension may be isolated in ways a line cannot show. */
        const plain = declared[1] === "enum" || declared[1] === "struct";
        top = { depth: 0, mainActor: !plain || attributed || MAIN_ACTOR_PROTOCOLS.test(trimmed) };
        member = null;
      }
    } else if (depth === 1 && top) {
      if (/^(?:@\w+(?:\([^)]*\))?\s+)*(?:(?:public|internal|fileprivate|private|static|nonisolated|mutating|override|final|lazy)\s+)*(func|var|let|init|subscript|enum|struct|class)\b/.test(trimmed)) {
        member = { depth: 1, mainActor: (attributed && !/\bnonisolated\b/.test(trimmed)) || MAIN_ACTOR_PROTOCOLS.test(trimmed) };
      }
    }
    if (top && !top.mainActor && depth >= 1 && member && !member.mainActor) {
      const match = call.exec(line);
      if (match) found.push(`${index + 1}: ${match[1]}`);
    }
    pendingAttribute = /^@MainActor\s*$/.test(trimmed);
    for (const character of line) {
      if (character === "{") depth += 1;
      else if (character === "}") {
        depth -= 1;
        if (depth === 0) {
          top = null;
          member = null;
        }
      }
    }
  });
  return found;
}

describe("main-actor enums called off the main actor", () => {
  const enums = new Set(["OrderWording"]);

  it("are found in a plain enum's static and left alone in a view or a marked type", () => {
    const plain = [
      "enum AutoWording {",
      "    static func slot(_ when: Date) -> String {",
      "        OrderWording.isolated(\"x\")",
      "    }",
      "}",
    ].join("\n");
    expect(offActorCalls(plain, enums)).toEqual(["3: OrderWording"]);
    const marked = ["@MainActor", "enum AutoWording {", "    static func slot() -> String { OrderWording.isolated(\"x\") }", "}"].join("\n");
    expect(offActorCalls(marked, enums)).toEqual([]);
    const view = ["struct Card: View {", "    var body: some View { Text(OrderWording.isolated(\"x\")) }", "}"].join("\n");
    expect(offActorCalls(view, enums)).toEqual([]);
    const member = ["struct Plan {", "    @MainActor", "    func title() -> String {", "        OrderWording.isolated(\"x\")", "    }", "}"].join("\n");
    expect(offActorCalls(member, enums)).toEqual([]);
    const words = ["enum Plain {", "    static let note = \"OrderWording.isolated\"", "}"].join("\n");
    expect(offActorCalls(words, enums)).toEqual([]);
  });

  it("are never called from a type or member that is not on the main actor", () => {
    const sources = APP_FOLDERS.flatMap((folder) => swiftSources(folder));
    const marked = mainActorEnums(sources.map((source) => source.text));
    /* A guard that finds nothing passes, so it says what it read. */
    expect(marked.has("OrderWording")).toBe(true);
    expect(marked.has("RemovalQuestion")).toBe(true);
    const found = sources.flatMap(({ file, text }) => offActorCalls(text, marked).map((hit) => `${file}:${hit}`));
    expect(found).toEqual([]);
  });
});
