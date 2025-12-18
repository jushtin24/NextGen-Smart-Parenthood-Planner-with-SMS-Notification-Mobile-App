// functions/src/index.ts
import { Timestamp } from "firebase-admin/firestore";
import { onDocumentWritten, onDocumentCreated } from "firebase-functions/v2/firestore";
import { onSchedule } from "firebase-functions/v2/scheduler";
import { DateTime } from "luxon";
import { db } from "./firebase.js";
import { nowMnl, ZONE, parseDateTime, startOfDay } from "./time.js";
import { sendPushToUser } from "./push.js";
import { normalizePh } from "./phone.js";
import { logSend, markResult, Kind } from "./outbox.js";
import { IPROG_API_TOKEN, sendSms, scheduleSmsReminder } from "./iprogsms.js";

// callable helpers (unchanged)
export { lookupPhoneForReset, resetPasswordForUid } from "./auth.js";

/* ----------------- helpers ----------------- */

// Accept more frequency wordings
function computeNextReminder(current: DateTime, frequencyRaw: string): DateTime {
  const f = (frequencyRaw || "").trim().toLowerCase();

  // common words
  if (f.includes("thrice")) return current.plus({ hours: 8 });
  if (f.includes("twice"))  return current.plus({ hours: 12 });
  if (f.includes("once"))   return current.plus({ days: 1 });
  if (f.includes("daily"))  return current.plus({ days: 1 });

  // numeric “every N hours”
  const m = f.match(/every\s+(\d+)\s*hour/);
  if (m) {
    const h = Math.max(1, parseInt(m[1], 10));
    return current.plus({ hours: h });
  }

  // default once a day
  return current.plus({ days: 1 });
}

async function getUser(uid: string) {
  const u = await db.collection("NextGen").doc(uid).get();
  return u.exists ? u.data() : null;
}
function safeE164(u: any): string | null {
  return normalizePh(u?.phoneE164 || u?.phoneNumber);
}

/** Keep SMS ASCII-ish to avoid provider flags */
function sanitizeForSms(text: string): string {
  if (!text) return "";
  let t = text
    .replace(/[–—-−]/g, "-")
    .replace(/[“”]/g, '"')
    .replace(/[‘’]/g, "'")
    .replace(/…/g, "...")
    .replace(/[•·]/g, "-");
  t = t.normalize("NFKD").replace(/[^\x20-\x7E]/g, "");
  return t.replace(/\s+/g, " ").trim();
}

function parseProviderError(body: any): string {
  try {
    const obj = typeof body === "string" ? JSON.parse(body) : body;
    return String(obj?.message ?? obj?.error ?? "");
  } catch {
    return String(body ?? "");
  }
}

const LEAD_MINUTES = 2;
async function sendOrSchedule(to: string, message: string, dueAt: Date) {
  const now = nowMnl();
  const due = DateTime.fromJSDate(dueAt).setZone(ZONE);
  const minFuture = now.plus({ minutes: LEAD_MINUTES });
  if (due <= minFuture) return await sendSms(to, message);
  return await scheduleSmsReminder(to, message, due.toJSDate());
}

function providerAccepted(body: any): { accepted: boolean; detail: string } {
  try {
    const parsed = typeof body === "string" ? JSON.parse(body) : body;
    const ok =
      parsed?.status === "success" ||
      parsed?.success === true ||
      String(parsed?.status).toLowerCase() === "ok";
    return { accepted: !!ok, detail: String(parsed?.message ?? "") };
  } catch {
    return { accepted: false, detail: String(body ?? "") };
  }
}

/** Push + (optional) SMS */
async function sendBoth(
  uid: string,
  push: {
    title: string;
    body: string;
    type: "med" | "fertility" | "appointment" | "chat";
    data?: Record<string, string>;
  },
  sms?: { kind: Kind; message: string; dueAt: Date }
) {
  await sendPushToUser(uid, push);
  if (!sms) return; // chat remains push-only by just not passing sms

  const user = await getUser(uid);
  const to = safeE164(user);

  if (!user) { console.log(`[sendBoth][${uid}] No NextGen profile. SMS skipped.`); return; }
  if (!to)   { console.log(`[sendBoth][${uid}] No phoneE164/phoneNumber. SMS skipped.`); return; }
  if (user?.smsOptOut) { console.log(`[sendBoth][${uid}] smsOptOut=true. SMS skipped.`); return; }

  const cleanMessage = sanitizeForSms(sms.message);

  const log = await logSend(db, {
    userId: uid,
    to,
    kind: sms.kind,
    dueAt: Timestamp.fromDate(sms.dueAt),
    message: cleanMessage,
  });
  if ((log as any).skipped) { console.log(`[sendBoth][${uid}] Outbox dedupe: skipped.`); return; }

  try {
    const r: any = await sendOrSchedule(to, cleanMessage, sms.dueAt);
    const { accepted, detail } = providerAccepted(r.body);

    const update: any = {
      status: accepted ? "SENT" : "FAILED",
      httpStatus: r.status ?? null,
      responseBody: r.body ?? null,
      providerId: r.providerId ?? null,
      providerPhone: r.providerPhone ?? null,
      providerScheduledAt: r.providerScheduledAt ?? null,
    };
    if (!accepted && detail) update.error = detail;

    await markResult(db, (log as any).id, update);
    console.log(`[sendBoth][${uid}] SMS ${accepted ? "ok" : "failed"} http=${r.status}${detail ? " – " + detail : ""}`);
  } catch (e: any) {
    await markResult(db, (log as any).id, { status: "FAILED", error: String(e?.message || e) });
    console.error(`[sendBoth][${uid}] SMS error: ${String(e?.message || e)}`);
  }
}

/* -------------- derived fields on write -------------- */
export const prepareAppointmentFields = onDocumentWritten(
  { document: "Appointments/{id}", region: "asia-southeast1" },
  async (event) => {
    const after = event.data?.after;
    const data = after?.data();
    if (!data || !data.userId) return;

    let eventAt: DateTime | null = null;

    // Case A: exact timestamp provided
    if (data.dateTime?.toDate) {
      eventAt = DateTime.fromJSDate(data.dateTime.toDate(), { zone: ZONE });
    }

    // Case B: separate date + time (may be a range like "08:00 AM - 05:00 PM")
    if (!eventAt && data.date && data.time) {
      let timeStr: string = String(data.time || "").trim();

      // If it's a range, take the start time (left side)
      // e.g. "08:00 AM - 05:00 PM" -> "08:00 AM"
      const m = timeStr.match(/^([^–—-]+)[–—-]/); // handles -, – or —
      if (m && m[1]) timeStr = m[1].trim();

      // Fallback: if time is empty after parsing, use 08:00 AM
      if (!timeStr) timeStr = "08:00 AM";

      eventAt = parseDateTime(String(data.date), timeStr);
    }

    if (!eventAt || !eventAt.isValid) return;

    await after!.ref.set(
      {
        eventAt: Timestamp.fromMillis(eventAt.toMillis()),
        remindAt1D: Timestamp.fromMillis(eventAt.minus({ days: 1 }).toMillis()),
        remindAt1H: Timestamp.fromMillis(eventAt.minus({ hours: 1 }).toMillis()),
      },
      { merge: true }
    );
  }
);

export const prepareMedicationFields = onDocumentWritten(
  { document: "Medications/{uid}/Medications/{medId}", region: "asia-southeast1" },
  async (event) => {
    try {
      const after = event.data?.after;
      if (!after) return;
      const data = after.data();
      if (!data) return;

      // legacy as-needed docs: ignore silently
      if (data.isAsNeeded === true) return;

      const start = parseDateTime(String(data.startDate || ""), String(data.startTime || "00:00"));
      if (!start) return;

      const now = nowMnl();
      let next = start;
      const freq = String(data.frequency || "Once a Day");
      while (next <= now) next = computeNextReminder(next, freq);

      await after.ref.set(
        { nextReminderAt: Timestamp.fromMillis(next.toMillis()) },
        { merge: true }
      );
    } catch (e: any) {
      console.error(`[prepareMedicationFields] error: ${e?.message || e}`);
      // swallow – never throw from triggers
    }
  }
);


/* -------------- schedulers: meds -------------- */
export const medDueRunner = onSchedule(
  {
    schedule: "every 5 minutes",
    timeZone: ZONE,
    region: "asia-southeast1",
    // Keep secrets ONLY if you actually send SMS (we do).
    // If Secret Manager permissions ever break, the function can 500 on start.
    secrets: [IPROG_API_TOKEN],
  },
  async () => {
    // NEVER throw out of this handler
    try {
      const now = nowMnl();
      const windowStart = now.minus({ minutes: 5 });
      const windowEnd   = now.plus({ minutes: 5 });

      console.log(
        `[medDueRunner] window ${windowStart.toISO()} – ${windowEnd.toISO()} (${ZONE})`
      );

      // Lightweight query – no composite index needed
      let snap;
      try {
        snap = await db
          .collectionGroup("Medications")
          .where("nextReminderAt", ">=", Timestamp.fromMillis(windowStart.toMillis()))
          .where("nextReminderAt", "<=", Timestamp.fromMillis(windowEnd.toMillis()))
          // orderBy on same field is OK (single-field index)
          .orderBy("nextReminderAt", "asc")
          .limit(200)
          .get();
      } catch (qErr: any) {
        console.error(`[medDueRunner] query failed: ${qErr?.message || qErr}`);
        return; // exit gracefully; do not throw
      }

      console.log(`[medDueRunner] candidates: ${snap.size}`);

      for (const doc of snap.docs) {
        try {
          const med = doc.data() as any;

          if (med.isAsNeeded === true) {
            console.log(`[medDueRunner] skip legacy as-needed ${doc.id}`);
            continue;
          }

          const uid = doc.ref.parent.parent?.id;
          if (!uid) {
            console.warn(`[medDueRunner] missing uid for ${doc.id}`);
            continue;
          }

          const dueAt: Date = med.nextReminderAt?.toDate?.() || new Date();
          const dueDt = DateTime.fromJSDate(dueAt).setZone(ZONE);
          const timeStr = dueDt.toFormat("h:mm a");
          const title = "Medication Reminder";
          const body  = `Take ${med.name || "your medication"} at ${timeStr}.`;

          console.log(`[medDueRunner] SEND uid=${uid} medId=${doc.id} dueAt=${dueDt.toISO()}`);

          // Push + SMS (SMS skipped if no phone or opted out)
          await sendBoth(
            uid,
            { title, body, type: "med", data: { medId: doc.id, name: String(med.name || "") } },
            { kind: "MED_SCHEDULED", message: body, dueAt }
          );

          // Compute next reminder safely
          const freq = String(med.frequency || "Once a Day");
          let next = dueDt;
          do { next = computeNextReminder(next, freq); } while (next <= now);

          await doc.ref.update({ nextReminderAt: Timestamp.fromMillis(next.toMillis()) });
          console.log(`[medDueRunner] next for ${doc.id} -> ${next.toISO()}`);
        } catch (docErr: any) {
          console.error(`[medDueRunner] doc ${doc.id} failed: ${docErr?.message || docErr}`);
          // continue with other documents
        }
      }
    } catch (e: any) {
      // FINAL guard – absorb any unexpected exceptions
      console.error(`[medDueRunner] fatal error: ${e?.message || e}`);
      // DO NOT rethrow
    }
  }
);




/* -------------- schedulers: appointments -------------- */
export const apptRunner5m = onSchedule(
  {
    schedule: "every 5 minutes",
    timeZone: ZONE,
    region: "asia-southeast1",
    secrets: [IPROG_API_TOKEN],
  },
  async () => {
    const now = nowMnl();
    const windowStart = now.minus({ minutes: 5 });
    const windowEnd = now;

    // 1 day before
    const due1d = await db
      .collection("Appointments")
      .where("remindAt1D", ">=", Timestamp.fromMillis(windowStart.toMillis()))
      .where("remindAt1D", "<=", Timestamp.fromMillis(windowEnd.toMillis()))
      .limit(200)
      .get();

    for (const d of due1d.docs) {
      const data = d.data() as any;
      const uid = data.userId as string;
      if (!uid) continue;

      const whenAt = data.eventAt?.toDate ? DateTime.fromJSDate(data.eventAt.toDate()) : null;
      const timeStr = whenAt ? whenAt.setZone(ZONE).toFormat("h:mm a") : "";
      const body = `You have an Appointment tomorrow by ${timeStr}`;
      const dueAt = data.remindAt1D?.toDate?.() || new Date();

      await sendBoth(uid, { title: "Appointment", body, type: "appointment" }, { kind: "APPT_1D", message: body, dueAt });
    }

    // 1 hour before
    const due1h = await db
      .collection("Appointments")
      .where("remindAt1H", ">=", Timestamp.fromMillis(windowStart.toMillis()))
      .where("remindAt1H", "<=", Timestamp.fromMillis(windowEnd.toMillis()))
      .limit(200)
      .get();

    for (const d of due1h.docs) {
      const data = d.data() as any;
      const uid = data.userId as string;
      if (!uid) continue;

      const body = "You have an Appointment in 1 hour";
      const dueAt = data.remindAt1H?.toDate?.() || new Date();

      await sendBoth(uid, { title: "Appointment", body, type: "appointment" }, { kind: "APPT_1H", message: body, dueAt });
    }
  }
);

/* -------------- chat: push-only, instant -------------- */
export const chatNotify = onDocumentCreated(
  { document: "Messages/{threadId}/Messages/{messageId}", region: "asia-southeast1" },
  async (event) => {
    const data = event.data?.data() as any;
    if (!data) return;

    const toUid = data.toUid as string | undefined;
    const fromUid = data.fromUid as string | undefined;
    if (!toUid || !fromUid) return;

    const title = data.from === "doctor" ? "New message from your doctor" : "New message";
    const body = data.text || "You have a new message";

    // Push only (no SMS here)
    await sendPushToUser(toUid, {
      title,
      body,
      type: "chat",
      data: {
        threadId: event.params.threadId,
        professionalId: data.from === "doctor" ? (fromUid || "") : (data.toUid || ""),
      },
    });
  }
);

/* -------------- scheduler: fertility 20:00 -------------- */
export const fertilityDaily20 = onSchedule(
  {
    schedule: "0 20 * * *",
    timeZone: ZONE,
    region: "asia-southeast1",
    secrets: [IPROG_API_TOKEN],
  },
  async () => {
    const today = startOfDay(nowMnl());
    const tomorrow = today.plus({ days: 1 });

    const ftSnap = await db.collection("FertilityTracking").get();
    for (const d of ftSnap.docs) {
      const ft = d.data() as any;
      const uid = d.id;

      let ps = DateTime.fromMillis(Number(ft.periodStart || 0), { zone: ZONE }).startOf("day");
      if (!ps.isValid) continue;

      const CL = Number(ft.cycleLength || 28);
      const PL = Number(ft.periodLength || 5);

      while (ps.plus({ days: CL }) <= today) ps = ps.plus({ days: CL });

      const nextPs = ps.plus({ days: CL });
      const ovulation = ps.plus({ days: Math.floor(CL / 2) });
      const ovuStart = ovulation.minus({ days: 2 });
      const ovuEnd = ovulation.plus({ days: 2 });

      if (tomorrow.hasSame(nextPs, "day")) {
        const body = "Heads up: Tomorrow is predicted Period.";
        await sendBoth(uid, { title: "Period Tomorrow", body, type: "fertility" },
          { kind: "FERTILITY_DAY_BEFORE", message: body, dueAt: today.toJSDate() });
      }
      if (tomorrow.hasSame(ovulation, "day")) {
        const body = "Heads up: Tomorrow is predicted Ovulation.";
        await sendBoth(uid, { title: "Ovulation Tomorrow", body, type: "fertility" },
          { kind: "FERTILITY_DAY_BEFORE", message: body, dueAt: today.toJSDate() });
      }
      if (today >= ps && today <= ps.plus({ days: PL - 1 })) {
        const body = "Please log your Period symptoms today in NextGen.";
        await sendBoth(uid, { title: "Fertility", body, type: "fertility" },
          { kind: "FERTILITY_DAILY", message: body, dueAt: today.toJSDate() });
      }
      if (today >= ovuStart && today <= ovuEnd) {
        const body = "Please log your Ovulation symptoms today in NextGen.";
        await sendBoth(uid, { title: "Fertility", body, type: "fertility" },
          { kind: "FERTILITY_DAILY", message: body, dueAt: today.toJSDate() });
      }
    }
  }
);
