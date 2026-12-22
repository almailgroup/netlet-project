/**
 * Every request the Android app sends is one the server takes.
 *
 * The iPhone app has had this check since `iosRequests.test.ts`; Android had
 * none, and its client leaves a key out in two ways the Kotlin does not show
 * where the request is made (`TrpcClient.json`): a null is never written
 * (`explicitNulls = false`), and neither is a value equal to its default
 * (`encodeDefaults = false`) — which is how `commerce.recordView` once went
 * without its channel. This reads each `Procedure.query|mutation("…", In…)`
 * in the app and the `@Serializable` class it sends, and holds them to the
 * server's own procedure and zod input: it exists, it is the same kind, every
 * key the server needs is always written, and nothing the app writes is a key
 * the server does not know.
 */
import { readdirSync, readFileSync } from "node:fs";
import path from "node:path";
import { describe, expect, it } from "vitest";
import { appRouter } from "./index.js";

const APP = path.resolve(import.meta.dirname, "../../../Frontend/Android/app/src/main/java");

/** A key as it goes on the wire: `optional` may be left out (a null, or a value equal to its default). */
type Field = { name: string; optional: boolean; why: string; type: string };
type KotlinClass = { name: string; fields: Field[]; opaque: boolean; file: string };
type Call = { input: string | null; scope: string[]; kind: "query" | "mutation"; path: string; at: string };

function kotlinSources(dir: string): { file: string; text: string }[] {
  return readdirSync(dir, { withFileTypes: true }).flatMap(entry => {
    const full = path.join(dir, entry.name);
    if (entry.isDirectory()) return kotlinSources(full);
    return entry.name.endsWith(".kt") ? [{ file: path.relative(APP, full), text: readFileSync(full, "utf-8") }] : [];
  });
}

/** The source with its comments blanked, strings kept, every index where it was. */
export function withoutComments(text: string): string {
  let out = "";
  for (let i = 0; i < text.length; i += 1) {
    const c = text[i];
    if (text.startsWith('"""', i)) {
      const end = text.indexOf('"""', i + 3);
      const stop = end < 0 ? text.length : end + 3;
      out += text.slice(i, stop);
      i = stop - 1;
    } else if (c === '"') {
      let j = i + 1;
      while (j < text.length && text[j] !== '"' && text[j] !== "\n") j += text[j] === "\\" ? 2 : 1;
      out += text.slice(i, j + 1);
      i = j;
    } else if (c === "'" ) {
      let j = i + 1;
      while (j < text.length && text[j] !== "'" && text[j] !== "\n") j += text[j] === "\\" ? 2 : 1;
      out += text.slice(i, j + 1);
      i = j;
    } else if (c === "/" && text[i + 1] === "/") {
      const end = text.indexOf("\n", i);
      const stop = end < 0 ? text.length : end;
      out += " ".repeat(stop - i);
      i = stop - 1;
    } else if (c === "/" && text[i + 1] === "*") {
      const end = text.indexOf("*/", i + 2);
      const stop = end < 0 ? text.length : end + 2;
      out += text.slice(i, stop).replace(/[^\n]/g, " ");
      i = stop - 1;
    } else out += c;
  }
  return out;
}

/** The index just past the bracket that closes the one at `open`, strings skipped. */
function closing(text: string, open: number): number {
  const pairs: Record<string, string> = { "(": ")", "{": "}", "[": "]" };
  const stack: string[] = [];
  for (let i = open; i < text.length; i += 1) {
    const c = text[i];
    if (c === '"') {
      if (text.startsWith('"""', i)) {
        const end = text.indexOf('"""', i + 3);
        i = end < 0 ? text.length : end + 2;
        continue;
      }
      i += 1;
      while (i < text.length && text[i] !== '"') i += text[i] === "\\" ? 2 : 1;
      continue;
    }
    if (pairs[c]) stack.push(pairs[c]);
    else if (c === stack[stack.length - 1]) {
      stack.pop();
      if (stack.length === 0) return i + 1;
    }
  }
  return text.length;
}

/** The pieces between commas at the top level of `text`: not inside brackets, angle brackets or strings. */
function topLevelParts(text: string): string[] {
  const parts: string[] = [];
  let depth = 0;
  let angle = 0;
  let from = 0;
  for (let i = 0; i < text.length; i += 1) {
    const c = text[i];
    if (c === '"') {
      i += 1;
      while (i < text.length && text[i] !== '"') i += text[i] === "\\" ? 2 : 1;
    } else if ("([{".includes(c)) depth += 1;
    else if (")]}".includes(c)) depth -= 1;
    else if (c === "<" && /[\w?>]/.test(text[i - 1] ?? "")) angle += 1;
    else if (c === ">" && angle > 0 && text[i - 1] !== "-") angle -= 1;
    else if (c === "," && depth === 0 && angle === 0) {
      parts.push(text.slice(from, i));
      from = i + 1;
    }
  }
  parts.push(text.slice(from));
  return parts.map(p => p.trim()).filter(Boolean);
}

/** The named scopes (`object X {`, `class X … {`) of a file, each with where its body runs. */
function scopesIn(text: string): { name: string; start: number; end: number }[] {
  const scopes: { name: string; start: number; end: number }[] = [];
  for (const match of text.matchAll(/\b(?:object|class|interface)\s+(\w+)/g)) {
    let i = (match.index ?? 0) + match[0].length;
    while (/\s/.test(text[i] ?? "")) i += 1;
    if (text[i] === "<") i = text.indexOf(">", i) + 1;
    while (/[ \t]/.test(text[i] ?? "")) i += 1;
    if (text[i] === "(") i = closing(text, i);
    // Supertypes run to the body's brace, or the declaration ends with its line.
    let depth = 0;
    for (; i < text.length; i += 1) {
      const c = text[i];
      if (c === "(") depth += 1;
      else if (c === ")") depth -= 1;
      else if (depth === 0 && (c === "{" || c === "\n" || c === "=")) break;
    }
    if (text[i] !== "{") continue;
    scopes.push({ name: match[1], start: i, end: closing(text, i) });
  }
  return scopes;
}

function scopeAt(scopes: { name: string; start: number; end: number }[], index: number): string[] {
  return scopes.filter(s => s.start < index && index < s.end).sort((a, b) => a.start - b.start).map(s => s.name);
}

export function classesIn(file: string, source: string): KotlinClass[] {
  const text = withoutComments(source);
  const scopes = scopesIn(text);
  const found: KotlinClass[] = [];
  // An annotation may be written with its package (`@kotlinx.serialization.Serializable`): the last name is the one that counts.
  for (const match of text.matchAll(/@(?:[\w.]+\.)?Serializable(\([^)]*\))?\s+(?:@[\w.]+(?:\([^)]*\))?\s+)*(?:(?:internal|private|public)\s+)?(?:data\s+)?class\s+(\w+)\s*\(/g)) {
    const open = (match.index ?? 0) + match[0].length - 1;
    const params = text.slice(open + 1, closing(text, open) - 1);
    const fields: Field[] = [];
    for (const part of topLevelParts(params)) {
      const annotations = [...part.matchAll(/@(?:[\w.]+\.)?(\w+)(?:\(([^)]*)\))?/g)];
      if (annotations.some(a => a[1] === "Transient")) continue;
      const bare = part.replace(/@[\w.]+(?:\([^)]*\))?\s*/g, "");
      const property = /^(?:(?:private|internal|public|override)\s+)*(?:val|var)\s+(\w+)\s*:\s*([\s\S]+)$/.exec(bare.trim());
      if (!property) continue;
      const [type, ...rest] = property[2].split(/(?<![<>=!])=(?!=)/);
      const hasDefault = rest.length > 0;
      const always = annotations.some(a => a[1] === "EncodeDefault");
      const nullable = type.trim().endsWith("?");
      const wire = annotations.find(a => a[1] === "SerialName")?.[2]?.replace(/["\s]/g, "") ?? property[1];
      fields.push({
        name: wire,
        type: type.trim(),
        optional: !always && (nullable || hasDefault),
        why: nullable ? "a null is never written" : `it is not written when it equals its default (${rest.join("=").trim()})`,
      });
    }
    found.push({ name: [...scopeAt(scopes, match.index ?? 0), match[2]].join("."), fields, opaque: !!match[1], file });
  }
  return found;
}

export function callsIn(file: string, source: string): Call[] {
  const text = withoutComments(source);
  const scopes = scopesIn(text);
  const calls: Call[] = [];
  for (const match of text.matchAll(/Procedure\.(query|mutation)\s*\(/g)) {
    const open = (match.index ?? 0) + match[0].length - 1;
    const args = topLevelParts(text.slice(open + 1, closing(text, open) - 1));
    const route = /^"([^"]+)"$/.exec(args[0] ?? "");
    if (!route) continue;
    calls.push({
      path: route[1],
      kind: match[1] as Call["kind"],
      input: args.length >= 3 ? args[1].replace(/\s+/g, "") : null,
      scope: scopeAt(scopes, match.index ?? 0),
      at: `${file}:${text.slice(0, match.index).split("\n").length}`,
    });
  }
  return calls;
}

/* zod 4's own description of a schema, read the way a parse would walk it. */
type ZodLike = { _zod: { def: Record<string, unknown> & { type: string } }; safeParse: (value: unknown) => { success: boolean } };

function unwrap(schema: ZodLike | undefined): ZodLike | undefined {
  let at = schema;
  for (let i = 0; at && i < 12; i += 1) {
    const def = at._zod.def;
    if (["optional", "nullable", "default", "prefault", "readonly", "catch", "nonoptional"].includes(def.type)) at = def.innerType as ZodLike;
    else if (def.type === "pipe") at = def.in as ZodLike;
    else if (def.type === "lazy") at = (def.getter as () => ZodLike)();
    else return at;
  }
  return at;
}

type Shape = { keys: Map<string, ZodLike>; open: boolean };

function shapeOf(schema: ZodLike | undefined): Shape | undefined {
  const at = unwrap(schema);
  if (!at || at._zod.def.type !== "object") return undefined;
  const catchall = at._zod.def.catchall as ZodLike | undefined;
  return { keys: new Map(Object.entries(at._zod.def.shape as Record<string, ZodLike>)), open: !!catchall && catchall._zod.def.type !== "never" };
}

function elementShape(schema: ZodLike): Shape | undefined {
  const at = unwrap(schema);
  if (!at) return undefined;
  if (at._zod.def.type === "array") return shapeOf(at._zod.def.element as ZodLike);
  return shapeOf(at);
}

function shapesOf(schema: ZodLike | undefined): Shape[] {
  const at = unwrap(schema);
  if (!at) return [];
  if (at._zod.def.type === "union") return (at._zod.def.options as ZodLike[]).flatMap(option => shapesOf(option));
  const shape = shapeOf(at);
  return shape ? [shape] : [];
}

/** What a serializer expression sends: a class by name, a plain value, or JSON built by hand. */
type Sent = { kind: "class"; name: string } | { kind: "plain"; sample: unknown } | { kind: "hand" } | { kind: "list"; of: Sent } | { kind: "unknown" };

export function sentBy(expression: string): Sent {
  const e = expression.replace(/\.nullable$/, "");
  const list = /^(?:kotlinx\.serialization\.builtins\.)?ListSerializer\((.+)\)$/.exec(e);
  if (list) return { kind: "list", of: sentBy(list[1]) };
  if (/^(?:kotlinx\.serialization\.builtins\.)?MapSerializer\(/.test(e)) return { kind: "hand" };
  const named = /^([\w.]+)\.serializer\(\)$/.exec(e);
  if (!named) return { kind: "unknown" };
  const name = named[1].replace(/^(?:kotlinx\.serialization\.json\.|com\.netlet\.marketplace\.\w+\.)/, "");
  if (name === "JsonElement" || name === "JsonObject" || name === "JsonArray") return { kind: "hand" };
  if (name === "Int" || name === "Long") return { kind: "plain", sample: 1 };
  if (name === "Double" || name === "Float") return { kind: "plain", sample: 1.5 };
  if (name === "String") return { kind: "plain", sample: "text" };
  if (name === "Boolean") return { kind: "plain", sample: true };
  if (name === "Unit") return { kind: "hand" };
  return { kind: "class", name };
}

/**
 * Required keys the app's class may leave out that are set on every send by
 * how the request is built, each with where the code keeps that promise.
 */
const SET_ON_EVERY_SEND = new Map<string, string>([]);

describe("the Android app's requests", () => {
  const sources = kotlinSources(APP);
  const classes = new Map<string, KotlinClass[]>();
  for (const { file, text } of sources) for (const found of classesIn(file, text)) classes.set(found.name, [...(classes.get(found.name) ?? []), found]);
  const bySimpleName = new Map<string, KotlinClass[]>();
  for (const list of classes.values()) for (const one of list) {
    const simple = one.name.split(".").pop() ?? one.name;
    bySimpleName.set(simple, [...(bySimpleName.get(simple) ?? []), one]);
  }
  const calls = sources.flatMap(({ file, text }) => callsIn(file, text));
  const procedures = (appRouter as unknown as { _def: { procedures: Record<string, { _def: { type: string; inputs: ZodLike[] } }> } })._def.procedures;

  /** The class a name means where it is written: beside its scope first, as Kotlin resolves it. */
  function resolve(name: string, scope: string[]): KotlinClass | undefined {
    for (let depth = scope.length; depth >= 0; depth -= 1) {
      const found = classes.get([...scope.slice(0, depth), name].join("."));
      if (found?.length === 1) return found[0];
    }
    const loose = [...classes.entries()].filter(([full]) => full === name || full.endsWith(`.${name}`)).flatMap(([, list]) => list);
    if (loose.length === 1) return loose[0];
    const simple = bySimpleName.get(name.split(".").pop() ?? name) ?? [];
    return name.includes(".") ? undefined : simple.length === 1 ? simple[0] : undefined;
  }

  function fieldClass(type: string, owner: KotlinClass): KotlinClass | undefined {
    const bare = type.replace(/\?$/, "").replace(/^(?:List|Set)<(.+)>$/, "$1").replace(/\?$/, "").replace(/^com\.netlet\.marketplace\.\w+\./, "");
    if (!/^[A-Z][\w.]*$/.test(bare)) return undefined;
    return resolve(bare, owner.name.split(".").slice(0, -1));
  }

  it("reads a Kotlin class the way the client writes it", () => {
    const sample = `
      object SampleApi {
          /** A comment with a ) and a "quote". */
          @Serializable
          data class Outer(
              val id: Int,
              val note: String? = null, // left out when null
              val channel: String = "app",
              @SerialName("tagName") val label: String,
              @EncodeDefault val kind: String = "x",
              @Transient val local: Int = 0,
              val rows: List<Inner> = emptyList(),
          ) {
              @Serializable
              data class Inner(val a: Int, val b: Map<String, Int>? = null)
          }
          val one = Procedure.query("sample.one", Outer.serializer(), Int.serializer())
          val two = Procedure.mutation(
              "sample.two",
              ListSerializer(Outer.serializer()),
              JsonElement.serializer(),
          )
          val three = Procedure.query("sample.three", Int.serializer())
          @kotlinx.serialization.Serializable
          data class Named(@kotlinx.serialization.SerialName("repeat") val cadence: String, val day: String? = null)
      }`;
    const read = new Map(classesIn("Sample.kt", sample).map(c => [c.name, c]));
    expect([...read.keys()]).toEqual(["SampleApi.Outer", "SampleApi.Outer.Inner", "SampleApi.Named"]);
    // An annotation written with its package is the same annotation.
    expect(read.get("SampleApi.Named")?.fields.map(f => [f.name, f.optional])).toEqual([["repeat", false], ["day", true]]);
    expect(read.get("SampleApi.Outer")?.fields.map(f => [f.name, f.optional])).toEqual([
      ["id", false], ["note", true], ["channel", true], ["tagName", false], ["kind", false], ["rows", true],
    ]);
    expect(read.get("SampleApi.Outer.Inner")?.fields.map(f => [f.name, f.optional])).toEqual([["a", false], ["b", true]]);
    expect(callsIn("Sample.kt", sample).map(c => [c.path, c.kind, c.input, c.scope.join(".")])).toEqual([
      ["sample.one", "query", "Outer.serializer()", "SampleApi"],
      ["sample.two", "mutation", "ListSerializer(Outer.serializer())", "SampleApi"],
      ["sample.three", "query", null, "SampleApi"],
    ]);
    expect(sentBy("ListSerializer(Outer.serializer())")).toEqual({ kind: "list", of: { kind: "class", name: "Outer" } });
    expect(sentBy("kotlinx.serialization.json.JsonObject.serializer()")).toEqual({ kind: "hand" });
    expect(sentBy("com.netlet.marketplace.model.CustomerDefaults.serializer()")).toEqual({ kind: "class", name: "CustomerDefaults" });
  });

  it("reads the app's procedures and their types", () => {
    // A guard that finds nothing passes: it has read the app.
    expect(sources.length).toBeGreaterThan(200);
    expect(calls.length).toBeGreaterThan(400);
    expect(classes.size).toBeGreaterThan(300);
  });

  it("asks only for procedures the server has, as the kind they are", () => {
    const wrong = calls.flatMap(call => {
      const procedure = procedures[call.path];
      if (!procedure) return [`${call.at} ${call.path}: no such procedure`];
      return procedure._def.type === call.kind ? [] : [`${call.at} ${call.path}: the app sends a ${call.kind}, the server has a ${procedure._def.type}`];
    });
    expect(wrong).toEqual([]);
  });

  /* A recording is found by its procedure's name, so one named for a
     procedure the server has not got keeps a wrong path's tests green: the
     Arabic name's draft was recorded under `inventory.…` while the server's
     is `inventory.products.…`. The plain routes' answers are named apart. */
  it("keeps every recording under a procedure the server has", () => {
    const PLAIN_ROUTES = new Set(["demo.applications.documents.json", "demo.media.json", "demo.media.profile.json", "demo.media.review.json", "demo.products.12.catalogues.json"]);
    const stale: string[] = [];
    let read = 0;
    for (const folder of ["Frontend/iOS/NetLet/Resources/Demo", "Frontend/Android/app/src/debug/assets"]) {
      for (const file of readdirSync(path.resolve(import.meta.dirname, "../../..", folder))) {
        if (!file.startsWith("demo.") || !file.endsWith(".json") || PLAIN_ROUTES.has(file)) continue;
        read += 1;
        const parts = file.slice("demo.".length, -".json".length).split(".");
        // The name is the procedure, then a variant: the longest prefix that is a procedure counts.
        if (!parts.some((_, n) => procedures[parts.slice(0, parts.length - n).join(".")])) stale.push(`${folder}/${file}`);
      }
    }
    expect(read).toBeGreaterThan(400);
    expect(stale).toEqual([]);
  });

  it("writes every key the server needs and none it would drop", () => {
    const problems: string[] = [];
    let compared = 0;
    let nested = 0;
    let byHand = 0;
    /* Which keys some procedure sending a class takes, so a shared class's
       optional field, left out by the procedure that does not take it, is
       not called dropped. */
    const takenByClass = new Map<string, Set<string>>();
    for (const call of calls) {
      const sent = call.input ? sentBy(call.input) : undefined;
      const one = sent?.kind === "class" ? resolve(sent.name, call.scope) : undefined;
      if (!one) continue;
      const set = takenByClass.get(one.name) ?? new Set<string>();
      for (const shape of shapesOf(procedures[call.path]?._def.inputs[0])) for (const key of shape.keys.keys()) set.add(key);
      takenByClass.set(one.name, set);
    }

    function compare(sent: KotlinClass, shape: Shape, where: string, top: string | undefined, depth: number, union?: Set<string>): string[] {
      const found: string[] = [];
      for (const [key, schema] of shape.keys) {
        const mayOmit = schema.safeParse(undefined).success;
        const field = sent.fields.find(f => f.name === key);
        if (!field && !mayOmit) found.push(`${where}: never sends "${key}", which the server needs`);
        else if (field?.optional && !mayOmit && !union && !(top && SET_ON_EVERY_SEND.has(`${top} ${key}`)))
          found.push(`${where}: "${key}" of ${sent.name} may be left out (${field.why}), and the server needs it`);
        if (field && depth < 4) {
          const inner = fieldClass(field.type, sent);
          const innerShape = elementShape(schema);
          if (inner && innerShape && !inner.opaque) {
            nested += 1;
            found.push(...compare(inner, innerShape, `${where} › ${key}`, undefined, depth + 1));
          }
        }
      }
      if (shape.open) return found;
      for (const field of sent.fields) {
        if (shape.keys.has(field.name)) continue;
        if (field.optional && top && takenByClass.get(sent.name)?.has(field.name)) continue;
        if (field.optional && union?.has(field.name)) continue;
        found.push(`${where}: sends "${field.name}", which the server drops`);
      }
      return found;
    }

    for (const call of calls) {
      const procedure = procedures[call.path];
      if (!procedure) continue;
      const inputs = procedure._def.inputs;
      const where = `${call.at} ${call.path}`;
      if (call.input === null) {
        const shape = shapeOf(inputs[0]);
        if (shape) for (const [key, schema] of shape.keys) if (!schema.safeParse(undefined).success) problems.push(`${where}: sends nothing, the server needs "${key}"`);
        else if (inputs[0] && !inputs[0].safeParse(undefined).success && !shape) problems.push(`${where}: sends nothing, the server needs an input`);
        compared += 1;
        continue;
      }
      const sent = sentBy(call.input);
      if (sent.kind === "hand") {
        byHand += 1;
        continue;
      }
      if (sent.kind === "unknown") {
        problems.push(`${where}: cannot read what ${call.input} sends`);
        continue;
      }
      if (inputs.length === 0) {
        problems.push(`${where}: sends ${call.input}, the server takes no input`);
        continue;
      }
      if (sent.kind === "plain") {
        compared += 1;
        if (!inputs[0].safeParse(sent.sample).success) problems.push(`${where}: sends a bare ${typeof sent.sample}, which the server refuses`);
        continue;
      }
      if (sent.kind === "list") {
        compared += 1;
        const at = unwrap(inputs[0]);
        if (at?._zod.def.type !== "array") problems.push(`${where}: sends a list, the server takes ${at?._zod.def.type}`);
        continue;
      }
      const one = resolve(sent.name, call.scope);
      if (!one) {
        problems.push(`${where}: no single @Serializable class named ${sent.name}`);
        continue;
      }
      if (one.opaque) {
        byHand += 1;
        continue;
      }
      const shapes = shapesOf(inputs[0]);
      if (shapes.length === 0) {
        problems.push(`${where}: sends ${one.name}, the server's input is neither an object nor a union of them`);
        continue;
      }
      compared += 1;
      const union = shapes.length > 1 ? new Set(shapes.flatMap(shape => [...shape.keys.keys()])) : undefined;
      const tries = shapes.map(shape => compare(one, shape, where, call.path, 0, union));
      if (!tries.some(t => t.length === 0)) problems.push(...tries.sort((a, b) => a.length - b.length)[0]);
    }
    console.log(`compared ${compared} of ${calls.length} requests, ${nested} nested classes, ${byHand} built by hand`);
    expect(compared).toBeGreaterThan(350);
    expect(problems).toEqual([]);
  });
});
