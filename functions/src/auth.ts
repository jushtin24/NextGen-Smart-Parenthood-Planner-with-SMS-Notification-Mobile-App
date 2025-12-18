import { getApps, initializeApp } from "firebase-admin/app";
if (!getApps().length) initializeApp();

import { onCall, HttpsError } from "firebase-functions/v2/https";
import { getAuth } from "firebase-admin/auth";
import { getFirestore } from "firebase-admin/firestore";
import { normalizePh } from "./phone.js";

const db = getFirestore();

/** Step 1: verify last4 to return uid/email/phone for OTP */
export const lookupPhoneForReset = onCall({ region: "asia-southeast1" }, async (req) => {
  const identifier = String(req.data?.identifier || "").trim().toLowerCase();
  const last4 = String(req.data?.last4 || "").trim();
  if (!identifier || last4.length !== 4) {
    throw new HttpsError("invalid-argument", "identifier and last4 are required");
  }

  const isEmail = identifier.includes("@");
  const snap = await db.collection("NextGen")
    .where(isEmail ? "email" : "username", "==", identifier)
    .limit(1)
    .get();
  if (snap.empty) throw new HttpsError("not-found", "account not found");

  const doc = snap.docs[0];
  const data = doc.data() as any;

  const phone = normalizePh(data.phoneE164 || data.phoneNumber);
  if (!phone) throw new HttpsError("failed-precondition", "no phone on file");

  const digits = phone.replace(/\D+/g, "");
  if (digits.slice(-4) !== last4) {
    throw new HttpsError("permission-denied", "last4 mismatch");
  }

  return { uid: doc.id, email: data.email || null, phoneE164: phone };
});

/** Step 2: after OTP, allow reset if caller’s phone matches target’s phone (or same UID) */
export const resetPasswordForUid = onCall({ region: "asia-southeast1" }, async (req) => {
  const authCtx = req.auth;
  if (!authCtx) throw new HttpsError("unauthenticated", "Sign-in required.");

  const targetUid = String(req.data?.targetUid || "");
  const newPassword = String(req.data?.newPassword || "");
  if (!targetUid) throw new HttpsError("invalid-argument", "targetUid required");
  if (newPassword.length < 6) throw new HttpsError("invalid-argument", "Password too short");

  const snap = await db.collection("NextGen").doc(targetUid).get();
  if (!snap.exists) throw new HttpsError("not-found", "Profile not found");
  const target = snap.data() || {};
  const targetPhone = normalizePh(target.phoneE164 || target.phoneNumber) || null;

  const callerRecord = await getAuth().getUser(authCtx.uid);
  const callerPhone = callerRecord.phoneNumber || null;

  const ownershipOk =
    authCtx.uid === targetUid ||
    (!!callerPhone && !!targetPhone && callerPhone === targetPhone);

  if (!ownershipOk) throw new HttpsError("permission-denied", "Not allowed to reset this account.");

  await getAuth().updateUser(targetUid, { password: newPassword });
  return { ok: true };
});
