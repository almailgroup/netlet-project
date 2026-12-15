/**
 * The card networks' and PayPal's own marks (`content/paymentMarks.ts`), and
 * the small white badge a shop shows each in to say it takes that card.
 */
import { PAYMENT_MARKS, type PaymentMarkName } from "@/content/paymentMarks";

/** One mark, drawn in its own colours, or in its `onDark` ones on a card's face. */
export function PaymentMark({ name, onDark = false, className }: { name: PaymentMarkName; onDark?: boolean; className?: string }) {
  const drawing = PAYMENT_MARKS[name];
  return (
    <svg viewBox={drawing.box.join(" ")} className={className} aria-hidden focusable="false">
      {drawing.layers.map((layer, index) => (
        <path key={index} d={layer.d} fill={onDark ? (layer.onDark ?? layer.fill) : layer.fill} fillRule="evenodd" />
      ))}
    </svg>
  );
}

/**
 * A network's mark on a white badge with a hairline rim, the size card
 * networks are shown at beside a card box. American Express's badge is its
 * own blue with its words in white, as its acceptance mark is drawn: its
 * mark is a blue box with the words cut out, so it sits on a white square
 * the size of the badge's height, inside the blue. `dim` once another
 * network is the one recognised.
 */
export function MarkBadge({ name, dim = false, size = "md" }: { name: PaymentMarkName; dim?: boolean; size?: "sm" | "md" }) {
  const box = size === "sm" ? "h-6 w-9 rounded-[5px]" : "h-7 w-11 rounded-[6px]";
  if (name === "amex") {
    return (
      <span aria-hidden className={`grid shrink-0 place-items-center overflow-hidden bg-[#006fcf] transition-opacity duration-200 ${box} ${dim ? "opacity-35" : ""}`}>
        <span className="relative h-full aspect-square">
          <span className="absolute inset-[1%] bg-white" />
          <PaymentMark name="amex" className="relative size-full" />
        </span>
      </span>
    );
  }
  return (
    <span
      aria-hidden
      className={`grid shrink-0 place-items-center overflow-hidden border border-[#dfe5ee] bg-white transition-opacity duration-200 ${box} ${dim ? "opacity-35" : ""}`}
    >
      <PaymentMark name={name} className={name === "visa" ? "h-[46%] w-auto" : "h-[62%] w-auto"} />
    </span>
  );
}
