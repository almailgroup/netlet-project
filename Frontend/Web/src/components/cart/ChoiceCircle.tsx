/**
 * The circle beside a bag line, a store and All, on the owner's word (a
 * picture of a shop's cart: "you should be able to choose what products you
 * want the price for and only checkout for those products").
 *
 * A checkbox to a screen reader and a keyboard (`role="checkbox"`, with
 * `mixed` for a store or All with some of its lines chosen), drawn as a navy
 * disc with a white tick when chosen, a white minus when partly, and an empty
 * ring when left out. The disc is 22px and the press 44px a side under a
 * coarse pointer — the button is the target and the disc a span inside it,
 * `DiscButton`'s rule, so the bigger hit area never moves the row.
 */
import { Check, Minus } from "lucide-react";

export type ChoiceState = "all" | "none" | "some";

export function ChoiceCircle({ state, label, onToggle, className = "", word }: {
  state: ChoiceState;
  /** What choosing it does, said whole: "Include Smart watch in this checkout". */
  label: string;
  /** Pressed: true to choose, false to leave out. Some chosen chooses all. */
  onToggle: (chosen: boolean) => void;
  className?: string;
  /** A word drawn after the disc and pressed with it ("All"). The name starts
      with it, so somebody driving the page by voice can say what they see. */
  word?: string;
}) {
  const checked = state === "all" ? true : state === "some" ? "mixed" : false;
  const disc = (
    <span
      aria-hidden
      className={`grid size-[22px] place-items-center rounded-full border-2 transition-colors duration-150 ${
        state === "none" ? "border-[#6f7f99] bg-white" : "border-[#0a285a] bg-[#0a285a] text-white"
      }`}
    >
      {state === "all" ? <Check className="size-3.5" strokeWidth={3.2} /> : state === "some" ? <Minus className="size-3.5" strokeWidth={3.2} /> : null}
    </span>
  );
  return (
    <button
      type="button"
      role="checkbox"
      aria-checked={checked}
      aria-label={label}
      onClick={() => onToggle(state !== "all")}
      className={`choice-circle shrink-0 rounded-full ${
        word ? "inline-flex min-h-11 items-center pe-3 pointer-fine:min-h-8" : "grid size-11 place-items-center pointer-fine:size-8"
      } ${className}`}
    >
      {word ? (
        <>
          {/* The disc keeps its own square, so it lines up with the items' circles under it. */}
          <span className="grid size-11 shrink-0 place-items-center pointer-fine:size-8">{disc}</span>
          <span aria-hidden className="text-[14px] font-bold text-[#0a285a]">{word}</span>
        </>
      ) : disc}
    </button>
  );
}
