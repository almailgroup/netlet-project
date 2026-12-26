/**
 * How an answer is typed onto the page, on the owner's word ("use the
 * typewriter animation for giving the response").
 *
 * A model's words arrive in lumps — a sentence, then nothing for half a
 * second, then three — so drawn as they land an answer jumps. What has
 * arrived is held here instead and let out a letter at a time at a steady
 * pace, which hurries when there is a lot waiting (`typeRate`): the page is
 * never more than a few seconds behind the model, and a long answer is not a
 * long wait.
 *
 * Pure, with a twin in each app (`Typewriter.swift`, `Typewriter.kt`) on the
 * same cases: how many letters are due is the caller's clock, and where that
 * leaves the text is `typeOn`. Four things are never seen half-written:
 *
 * - a marker (`[[search: …]]`, `[[ask: …]]`), which the page draws as a shelf
 *   or a question: a whole one is stepped over at once and one still
 *   arriving is waited for;
 * - a list's dash, which would flash as a paragraph reading "-": it comes with
 *   the first letter after it;
 * - spaces and line breaks, which come with the letter after them;
 * - a letter made of several characters: an accent, a vowel mark, a flag, an
 *   emoji and its skin.
 */

/** Letters a second when nothing much is waiting: quick to read, plainly typed. */
export const TYPE_RATE = 55;
/** The more is waiting the quicker it types: a long answer never lags its words by more than a few seconds. */
export const TYPE_CATCH_UP = 2.4;

/** How many letters a second to type with `waiting` of them still to come. */
export function typeRate(waiting: number): number {
  return Math.max(TYPE_RATE, waiting / TYPE_CATCH_UP);
}

const JOINER = 0x200d;
const MARK = /^\p{M}$/u;
const isExtender = (point: number, char: string) =>
  MARK.test(char) || (point >= 0xfe00 && point <= 0xfe0f) || (point >= 0x1f3fb && point <= 0x1f3ff);
const isFlag = (point: number) => point >= 0x1f1e6 && point <= 0x1f1ff;

/** Where the whole letter starting at `at` ends. */
function letterEnd(text: string, at: number): number {
  const first = text.codePointAt(at)!;
  let end = at + String.fromCodePoint(first).length;
  if (isFlag(first) && end < text.length && isFlag(text.codePointAt(end)!)) end += 2;
  while (end < text.length) {
    const point = text.codePointAt(end)!;
    const char = String.fromCodePoint(point);
    if (point === JOINER) {
      end += 1;
      if (end < text.length) end += String.fromCodePoint(text.codePointAt(end)!).length;
    } else if (isExtender(point, char)) end += char.length;
    else break;
  }
  return end;
}

/** Whether only spaces stand between `at` and the start of its line. */
function startsLine(text: string, at: number): boolean {
  let before = at - 1;
  while (before >= 0 && (text[before] === " " || text[before] === "\t")) before -= 1;
  return before < 0 || text[before] === "\n";
}

/**
 * Types up to `letters` more of `text`, of which `shown` characters are on the
 * page, and answers how many characters are now. `arriving` while the model
 * may still add to it: then a marker or a list's dash at the very end is
 * waited for, and once it is not, whatever is left is simply typed.
 */
export function typeOn(text: string, shown: number, letters: number, arriving: boolean): number {
  let at = shown;
  let left = letters;
  for (;;) {
    let next = at;
    /* Everything that comes free with the next letter. */
    for (;;) {
      if (next >= text.length) return arriving ? at : text.length;
      if (/\s/.test(text[next])) { next += 1; continue; }
      if (text.startsWith("[[", next)) {
        const close = text.indexOf("]]", next);
        if (close !== -1) { next = close + 2; at = next; continue; }
        if (arriving) return at;
      }
      if (arriving && text[next] === "[" && next === text.length - 1) return at;
      if (/[-•*]/.test(text[next]) && startsLine(text, next)) {
        if (/^[-•*]\s/.test(text.slice(next, next + 2))) { next += 2; continue; }
        if (arriving && next === text.length - 1) return at;
      }
      break;
    }
    if (left < 1) return at;
    at = letterEnd(text, next);
    left -= 1;
  }
}
