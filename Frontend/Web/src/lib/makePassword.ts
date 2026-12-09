/**
 * A password NetLet suggests for a driver's new login: three groups of four,
 * from letters and digits a person can read out without mixing them up (no
 * O and 0, I, l and 1, S and 5), so it survives being said down a phone or
 * written on a note. Twelve characters from 54 is about 69 bits, held to the
 * shop's own floor like any typed one.
 */
import { checkPassword } from "@shared/auth/passwordStrength";

const LETTERS = "abcdefghjkmnpqrtuvwxyzABCDEFGHJKLMNPQRTUVWXYZ";
const DIGITS = "23456789";
const ALPHABET = LETTERS + DIGITS;

function pick(from: string, random: number): string {
  return from[random % from.length];
}

export function makePassword(): string {
  for (;;) {
    const bytes = new Uint32Array(12);
    crypto.getRandomValues(bytes);
    const characters = Array.from(bytes, byte => pick(ALPHABET, byte));
    /* At least one digit and one capital, so it reads as a password to
       anybody who expects one. */
    characters[1] = pick(DIGITS, bytes[1]);
    characters[4] = pick("ABCDEFGHJKLMNPQRTUVWXYZ", bytes[4]);
    const password = `${characters.slice(0, 4).join("")}-${characters.slice(4, 8).join("")}-${characters.slice(8).join("")}`;
    if (checkPassword(password).acceptable) return password;
  }
}
