// functions/src/outbox.ts
import { Firestore, FieldValue } from "firebase-admin/firestore";
import * as crypto from "crypto";

export type Kind =
  | "MED_SCHEDULED"
  // | "MED_AS_NEEDED"   // ← removed (no more as-needed blasts)
  | "APPT_1D"
  | "APPT_1H"
  | "FERTILITY_DAY_BEFORE"
  | "FERTILITY_DAILY";

export function dedupeId(parts: string[]): string {
  return crypto.createHash("sha1").update(parts.join("|"), "utf8").digest("hex");
}

function withoutUndefined<T extends Record<string, any>>(obj: T): Partial<T> {
  const out: Partial<T> = {};
  for (const [k, v] of Object.entries(obj)) if (v !== undefined) (out as any)[k] = v;
  return out;
}

export async function logSend(db: Firestore, data: any) {
  const id = dedupeId([
    data.userId,
    data.kind,
    String(data.dueAt?.toMillis?.() ?? data.dueAt),
    data.to,
    data.message || "",
  ]);
  const ref = db.collection("SmsOutbox").doc(id);
  const snap = await ref.get();
  if (snap.exists) return { skipped: true, id };
  await ref.set(withoutUndefined({ ...data, createdAt: FieldValue.serverTimestamp() }));
  return { skipped: false, id };
}

export async function markResult(
  db: Firestore,
  id: string,
  result: {
    status: "SENT" | "FAILED" | "SKIPPED";
    httpStatus?: number;
    responseBody?: string;
    providerId?: number;
    providerScheduledAt?: string;
    error?: string;
  }
) {
  const clean = withoutUndefined({ ...result, sentAt: FieldValue.serverTimestamp() });
  await db.collection("SmsOutbox").doc(id).set(clean, { merge: true });
}
