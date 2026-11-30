import { useState } from "react";
import type { MessageKey } from "@shared/i18n/dictionary";

/**
 * A form's problems, said under each box once Submit has been pressed, with
 * the first one focused.
 *
 * Never the browser's bubble — "Please fill out this field", in the browser's
 * language rather than the page's, gone the moment the pointer moves — and
 * never a button greyed out over an empty box with no sentence beside it.
 * `problems` lists the boxes in the order they are drawn, a null meaning
 * nothing is wrong there; `ids` names each one's control (a fieldset focuses
 * its first input). The form is `noValidate` and asks `passes()` on submit.
 */
export function useFormProblems<K extends string>(problems: Record<K, MessageKey | null>, ids: Record<K, string>) {
  const [tried, setTried] = useState(false);
  return {
    /** The problem to draw under a box, once Submit has been pressed. */
    shown: (key: K): MessageKey | null => (tried ? problems[key] : null),
    /** True when the form may go on; otherwise every problem is said and the first box focused. */
    passes: (): boolean => {
      setTried(true);
      const first = (Object.keys(problems) as K[]).find(key => problems[key]);
      if (!first) return true;
      const box = document.getElementById(ids[first]);
      const target = box?.matches("fieldset") ? box.querySelector<HTMLElement>("input, button, select, textarea") : box;
      target?.focus();
      return false;
    },
    /** After a form is sent, its next draft starts unjudged. */
    reset: () => setTried(false),
  };
}
