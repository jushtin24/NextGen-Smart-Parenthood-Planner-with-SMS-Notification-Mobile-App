// src/firebase.ts
import { getApps, initializeApp } from "firebase-admin/app";
import { getFirestore } from "firebase-admin/firestore";
import { getMessaging } from "firebase-admin/messaging";

// Initialize admin exactly once at module load
if (!getApps().length) {
  initializeApp();
}

export const db = getFirestore();
export const messaging = getMessaging();
