import { EMAIL_SHAPE } from "@/lib/emailShape";

/**
 * What is wrong with an address a portal form needs, or null — in the
 * portal's own folder, because its sentence is the portal's to load.
 */
export function emailProblem(value: string): "admin.formNeedEmail" | "auth.emailInvalid" | null {
  const trimmed = value.trim();
  if (!trimmed) return "admin.formNeedEmail";
  return EMAIL_SHAPE.test(trimmed) ? null : "auth.emailInvalid";
}

/** What is wrong with an address a portal form may leave out, or null. */
export function optionalEmailProblem(value: string): "auth.emailInvalid" | null {
  return value.trim() && !EMAIL_SHAPE.test(value.trim()) ? "auth.emailInvalid" : null;
}
