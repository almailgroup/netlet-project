/**
 * A desk's search box that a link can fill: the words in `?q=` start the box,
 * and the next link that brings other words brings them into it — the
 * portal's search opens People, Returns and the codes desk this way, searched
 * for the thing that was pressed. What is typed afterwards is the box's own;
 * the address is not rewritten letter by letter.
 */
import { useEffect, useRef, useState } from "react";
import { useSearch } from "wouter";

/** The box's words, their setter, and the words the address brought (empty for none). */
export function useLinkedSearch(): [string, (value: string) => void, string] {
  const address = useSearch();
  const linked = new URLSearchParams(address).get("q") ?? "";
  const [typed, setTyped] = useState(linked);
  const seen = useRef(linked);
  useEffect(() => {
    if (linked === seen.current) return;
    seen.current = linked;
    setTyped(linked);
  }, [linked]);
  return [typed, setTyped, linked];
}
