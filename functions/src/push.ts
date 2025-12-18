// src/push.ts
import { db, messaging } from "./firebase.js";

type PushType = "med" | "fertility" | "appointment" | "chat";

export async function sendPushToUser(
  uid: string,
  opts: { title: string; body: string; type: PushType; data?: Record<string, string> }
) {
  const snap = await db.collection("NextGen").doc(uid).collection("FcmTokens").get();
  const tokens = snap.docs.map(d => d.get("token")).filter(Boolean) as string[];
  if (tokens.length === 0) return { success: 0, failure: 0, reason: "no_tokens" };

  const typeToChannel: Record<PushType, string> = {
    med: "meds",
    fertility: "fertility",
    appointment: "appts",
    chat: "chat",
  };
  const channelId = typeToChannel[opts.type] ?? "meds";

  const message = {
    notification: { title: opts.title, body: opts.body },
    data: {
      type: opts.type,
      ...Object.fromEntries(Object.entries(opts.data || {}).map(([k, v]) => [k, String(v)])),
    },
    android: {
      priority: "high" as const,
      notification: { channelId, sound: "default" },
      ttl: 60 * 60 * 1000,
    },
    apns: { payload: { aps: { sound: "default", contentAvailable: true } } },
    tokens,
  };

  const res = await messaging.sendEachForMulticast(message);
  res.responses.forEach((r, i) => {
    if (!r.success && r.error?.code === "messaging/registration-token-not-registered") {
      const t = tokens[i];
      db.collection("NextGen").doc(uid).collection("FcmTokens").doc(t).delete().catch(()=>{});
    }
  });
  return { success: res.successCount, failure: res.failureCount };
}
