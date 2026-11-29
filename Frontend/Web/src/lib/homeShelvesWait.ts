/**
 * When the home page draws its shelves: once the catalogue is in and, for a
 * shopper who may get a personal rail, once those rails have answered.
 *
 * "Deals picked for you" and "Picked for you" sit among the shelves in the
 * owner's order and draw nothing until their answer is in (`RecommendedRail`'s
 * `quiet`). Drawn the moment the catalogue was, the shelves were then pushed
 * down by a rail arriving above them — a layout shift of 0.13 on a phone,
 * where the first rail starts inside the first screen. So the shelves wait
 * for the rails, the deals outline standing where they will be, for at most
 * `HOME_RAILS_WAIT_MS`; a rail later than that may still move them, which is
 * better than a page held for a slow recommendation.
 *
 * A shopper who cannot get a personal rail — signed out, nothing looked at on
 * this device, no bag — never waits, so a first visit is as quick as before.
 */
export const HOME_RAILS_WAIT_MS = 1200;

export function homeShelvesShown({ catalogReady, mayBePersonal, railsPending, waitedOut }: {
  catalogReady: boolean;
  /** Signed in (or not known yet), something viewed on this device, or a bag. */
  mayBePersonal: boolean;
  /** Either personal rail still waiting for its first answer. */
  railsPending: boolean;
  /** `HOME_RAILS_WAIT_MS` has passed since the page appeared. */
  waitedOut: boolean;
}): boolean {
  if (!catalogReady) return false;
  if (!mayBePersonal || waitedOut) return true;
  return !railsPending;
}
