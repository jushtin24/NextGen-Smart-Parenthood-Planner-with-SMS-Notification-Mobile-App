// functions/src/time.ts
import { DateTime } from "luxon";

export const ZONE = "Asia/Manila";
export const nowMnl = () => DateTime.now().setZone(ZONE);
export const startOfDay = (dt: DateTime) => dt.startOf("day");

export const parseDateTime = (date: string, time: string) => {
  const patterns = [
    "yyyy-LL-dd HH:mm", "yyyy-LL-dd H:mm",
    "yyyy/LL/dd HH:mm", "yyyy/LL/dd H:mm",
    "yyyy-LLL-dd hh:mm a", "yyyy-LLL-dd h:mm a",
    "MM/dd/yyyy HH:mm", "MM/dd/yyyy h:mm a",
  ];
  for (const p of patterns) {
    const dt = DateTime.fromFormat(`${date} ${time}`, p, { zone: ZONE });
    if (dt.isValid) return dt;
  }
  return null;
};
