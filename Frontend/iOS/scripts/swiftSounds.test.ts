import { readdirSync, readFileSync } from "node:fs";
import path from "node:path";
import { describe, expect, it } from "vitest";

/* Making an `AVAudioPlayer` sets the audio session's category, reads the file
   and wakes the audio server, which can keep whoever asked waiting. The Deals
   sound was made ready that way on the main thread three seconds after every
   launch, and a UI test's launch on GitHub's Mac once stood still for ninety
   seconds after its first frames. Every sound is `ChimePlayer`'s, which makes
   and plays it on a queue of its own; a player made anywhere else is the old
   shape. */
const PLAYER_MADE = [/\bAVAudioPlayer\s*\(/, /\.prepareToPlay\s*\(/];
const THE_ONE_PLACE = path.join("NetLet", "Utilities", "ChimePlayer.swift");

const IOS = path.resolve(import.meta.dirname, "..");
const APP_FOLDERS = ["NetLet", "NetLetShared", "NetLetWidgets"].map((folder) => path.join(IOS, folder));

function swiftSources(dir: string): { file: string; text: string }[] {
  return readdirSync(dir, { withFileTypes: true }).flatMap((entry) => {
    const full = path.join(dir, entry.name);
    if (entry.isDirectory()) return entry.name.startsWith(".") ? [] : swiftSources(full);
    return entry.name.endsWith(".swift") ? [{ file: path.relative(IOS, full), text: readFileSync(full, "utf-8") }] : [];
  });
}

/** The lines of a file that make or ready an audio player, comments left out. */
export function playersMade(text: string): number[] {
  return text.split("\n").flatMap((line, index) => {
    const code = line.replace(/\/\/.*$/, "");
    return PLAYER_MADE.some((shape) => shape.test(code)) ? [index + 1] : [];
  });
}

describe("an audio player in the app", () => {
  it("is found however it is written", () => {
    expect(playersMade("guard let sound = try? AVAudioPlayer(contentsOf: url) else { return }")).toEqual([1]);
    expect(playersMade("let p = try AVAudioPlayer (data: data)")).toEqual([1]);
    expect(playersMade("sound.prepareToPlay()")).toEqual([1]);
    expect(playersMade("private var player: AVAudioPlayer?")).toEqual([]);
    expect(playersMade("// AVAudioPlayer(contentsOf:) on the main thread was the bug")).toEqual([]);
    expect(playersMade("try? AVAudioSession.sharedInstance().setCategory(.record)")).toEqual([]);
  });

  it("is made only by ChimePlayer, on its own queue", () => {
    const sources = APP_FOLDERS.flatMap(swiftSources);
    expect(sources.length).toBeGreaterThan(250);
    expect(sources.some(({ file }) => file === THE_ONE_PLACE)).toBe(true);
    const found = sources
      .filter(({ file }) => file !== THE_ONE_PLACE)
      .flatMap(({ file, text }) => playersMade(text).map((line) => `${file}:${line}`));
    expect(found).toEqual([]);
  });
});
