/**
 * What the search panel says when "Refine with NetLet AI" did not answer.
 *
 * The plain results are already on screen either way; the note says why the
 * refined ones are not. The hourly ceiling is its own sentence — the shopper
 * can do something about it (wait) — and every other failure is the model
 * being unavailable. The app says the same (`SearchView.refine`).
 */
export type RefineNote = "search.refineTooMany" | "header.aiUnavailable";

export function refineNoteFor(error: unknown): RefineNote {
  const said = error instanceof Error ? error.message : "";
  return said === "search.refineTooMany" ? "search.refineTooMany" : "header.aiUnavailable";
}
