/**
 * Reading an answer aloud, by the browser's own speech (`speechSynthesis`).
 *
 * **Only a voice on the device is used** (`localService`): Chrome offers
 * Google's voices too, which send the words to Google to be spoken, and an
 * answer about somebody's order has no business there. With no such voice for
 * the page's language the button is not drawn, the rule every optional
 * control here follows.
 *
 * One answer speaks at a time: speech is the page's, so starting one stops
 * any other, and each answer hears its own utterance end — or be cut off —
 * and stops showing Stop. Leaving the page stops it.
 */
import { useCallback, useEffect, useRef, useState } from "react";

function synth(): SpeechSynthesis | null {
  return typeof window !== "undefined" && "speechSynthesis" in window ? window.speechSynthesis : null;
}

/** The device's own voice for the language, or null. */
function localVoice(arabic: boolean): SpeechSynthesisVoice | null {
  const speech = synth();
  if (!speech) return null;
  const want = arabic ? "ar" : "en";
  return speech.getVoices().find(voice => voice.localService && voice.lang.toLowerCase().startsWith(want)) ?? null;
}

/** Stops whatever the page is reading aloud — a chat closing, say. */
export function stopReadingAloud() {
  synth()?.cancel();
}

export function useReadAloud(arabic: boolean) {
  const [voice, setVoice] = useState<SpeechSynthesisVoice | null>(() => localVoice(arabic));
  const [speaking, setSpeaking] = useState(false);
  const current = useRef<SpeechSynthesisUtterance | null>(null);

  /* Voices arrive a moment after the page does, in Chrome by an event. */
  useEffect(() => {
    const speech = synth();
    if (!speech) return;
    const pick = () => setVoice(localVoice(arabic));
    pick();
    speech.addEventListener?.("voiceschanged", pick);
    return () => speech.removeEventListener?.("voiceschanged", pick);
  }, [arabic]);

  /* An answer that goes away stops its own words. */
  useEffect(() => () => {
    if (current.current) synth()?.cancel();
  }, []);

  const stop = useCallback(() => {
    synth()?.cancel();
    current.current = null;
    setSpeaking(false);
  }, []);

  const speak = useCallback((text: string) => {
    const speech = synth();
    if (!speech || !voice || !text.trim()) return;
    speech.cancel();
    const utterance = new SpeechSynthesisUtterance(text);
    utterance.voice = voice;
    utterance.lang = voice.lang;
    const done = () => {
      if (current.current !== utterance) return;
      current.current = null;
      setSpeaking(false);
    };
    utterance.onend = done;
    utterance.onerror = done;
    current.current = utterance;
    setSpeaking(true);
    speech.speak(utterance);
  }, [voice]);

  return { available: voice !== null, speaking, speak, stop };
}
