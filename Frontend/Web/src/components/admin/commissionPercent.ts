/**
 * A product's own commission rate as typed in its editor — a percentage
 * alone, on the owner's word ("keep only percentage"). Empty is no rate of its
 * own (the vendor's applies); anything else is held to the server's own shape
 * (`percentSchema` in `Backend/src/core/schemas.ts`): up to three digits and
 * two decimals, no more than 100. The app's twin is
 * `CommissionSection.percentProblem`, on the same cases.
 */
export function commissionPercentProblem(value: string): "admin.commissionPercentInvalid" | null {
  const typed = value.trim();
  if (!typed) return null;
  return /^\d{1,3}(\.\d{1,2})?$/.test(typed) && Number.parseFloat(typed) <= 100 ? null : "admin.commissionPercentInvalid";
}
