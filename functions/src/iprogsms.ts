import axios, { AxiosError } from "axios";
import { defineSecret } from "firebase-functions/params";
import { DateTime } from "luxon";

export const IPROG_API_TOKEN = defineSecret("IPROG_API_TOKEN");

const BASE = "https://sms.iprogtech.com/api/v1";
const ZONE = "Asia/Manila";
const DEFAULT_PROVIDER = 2;

export type ProviderResult = {
  status: number;
  body: string;
  providerId?: number | null;
  providerPhone?: string | null;
  providerScheduledAt?: string | null; // ISO string from provider
};

/** Convert +63 / 63 / 09 formats to iProg format: 639XXXXXXXXX (no plus). */
export function toIprogPhone(raw: string): string {
  const digits = String(raw || "").replace(/\D+/g, "");
  if (digits.startsWith("639") && digits.length === 12) return digits;            // 639XXXXXXXXX
  if (digits.startsWith("09")  && digits.length === 11) return "63" + digits.slice(1); // 09XXXXXXXXX -> 639XXXXXXXXX
  if (digits.startsWith("63")  && digits.length === 11) return "63" + digits.slice(2); // 63XXXXXXXXXX -> 639XXXXXXXXX
  if (raw.startsWith("+")) return digits.replace(/^\+/, "");                      // +63... -> 63...
  return digits;
}

/** Send now via /sms_messages */
export async function sendSms(to: string, message: string): Promise<ProviderResult> {
  const api = (process.env.IPROG_API_TOKEN || "").trim();
  if (!api) throw new Error("Missing IPROG_API_TOKEN");

  const phone = toIprogPhone(to);
  const url = `${BASE}/sms_messages?api_token=${encodeURIComponent(api)}`;
  const payload = {
    api_token: api,
    phone_number: phone,
    message,
    sms_provider: DEFAULT_PROVIDER,
  };

  try {
    const res = await axios.post(url, payload, {
      headers: { "Content-Type": "application/json", Accept: "application/json" },
      timeout: 15000,
      validateStatus: () => true,
    });
    const body = typeof res.data === "string" ? res.data : JSON.stringify(res.data);
    return { status: res.status, body, providerId: null, providerPhone: phone, providerScheduledAt: null };
  } catch (err) {
    const e = err as AxiosError;
    const status = e.response?.status ?? 500;
    const body =
      typeof e.response?.data === "string"
        ? e.response?.data
        : JSON.stringify(e.response?.data ?? { error: e.message });
    return { status, body, providerId: null, providerPhone: phone, providerScheduledAt: null };
  }
}

/** Schedule later via /message-reminders */
export async function scheduleSmsReminder(to: string, message: string, dueAt: Date): Promise<ProviderResult> {
  const api = (process.env.IPROG_API_TOKEN || "").trim();
  if (!api) throw new Error("Missing IPROG_API_TOKEN");

  const phone = toIprogPhone(to);
  // iProg wants: "YYYY-MM-DD hh:mma" in PH time (e.g., 2025-03-08 05:00AM)
  const scheduled_at = DateTime.fromJSDate(dueAt).setZone(ZONE).toFormat("yyyy-LL-dd hh:mma");

  const url = `${BASE}/message-reminders?api_token=${encodeURIComponent(api)}`;
  const payload = {
    api_token: api,
    phone_number: phone,
    message,
    scheduled_at,
    sms_provider: DEFAULT_PROVIDER,
  };

  try {
    const res = await axios.post(url, payload, {
      headers: { "Content-Type": "application/json", Accept: "application/json" },
      timeout: 15000,
      validateStatus: () => true,
    });

    const data = (res.data as any) ?? {};
    const id = data?.data?.id ?? null;
    const scheduledIso = data?.data?.scheduled_at ?? null;
    const body = typeof res.data === "string" ? res.data : JSON.stringify(res.data);

    return {
      status: res.status,
      body,
      providerId: id,
      providerPhone: phone,
      providerScheduledAt: scheduledIso,
    };
  } catch (err) {
    const e = err as AxiosError;
    const status = e.response?.status ?? 500;
    const body =
      typeof e.response?.data === "string"
        ? e.response?.data
        : JSON.stringify(e.response?.data ?? { error: e.message });
    return { status, body, providerId: null, providerPhone: phone, providerScheduledAt: null };
  }
}
