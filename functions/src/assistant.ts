import { createHash } from "node:crypto";
import { getFirestore } from "firebase-admin/firestore";
import { defineSecret } from "firebase-functions/params";
import { HttpsError, onCall } from "firebase-functions/https";
import { generateAssistantAnswer, nextQuota, parseAssistantInput } from "./assistantCore";

const geminiKey = defineSecret("GEMINI_API_KEY");

/** Authenticated, bounded, stateless proxy. No prompt or response is stored or logged. */
export const askAssistant = onCall({
  secrets: [geminiKey], minInstances: 0, maxInstances: 1, concurrency: 1,
  cpu: "gcf_gen1", memory: "256MiB", timeoutSeconds: 30,
}, async request => {
  if (!request.auth) throw new HttpsError("unauthenticated", "Sign in to use the online assistant.");
  let input;
  try { input = parseAssistantInput(request.data); }
  catch { throw new HttpsError("invalid-argument", "Use a general shopping question or a supported app-help topic. Do not include personal information."); }
  const now = Date.now();
  const day = new Date(now).toISOString().slice(0, 10);
  const uidHash = createHash("sha256").update(request.auth.uid).digest("hex");
  const db = getFirestore();
  const userRef = db.doc(`assistantQuota/${day}/users/${uidHash}`);
  const totalRef = db.doc(`assistantQuota/${day}`);
  try {
    await db.runTransaction(async tx => {
      const [user, total] = await Promise.all([tx.get(userRef), tx.get(totalRef)]);
      const next = nextQuota(user.data() ?? {}, total.data() ?? {}, now);
      tx.set(userRef, next.user);
      tx.set(totalRef, next.total);
    });
  } catch (error) {
    if (error instanceof Error && error.message === "quota-exceeded") throw new HttpsError("resource-exhausted", "The assistant has reached its free-use limit. Try again later.");
    throw new HttpsError("unavailable", "The online assistant is unavailable. Local app help still works.");
  }
  try {
    return { text: await generateAssistantAnswer(input, geminiKey.value()), source: "gemini" };
  } catch (error) {
    if (error instanceof Error && error.message === "quota-exceeded") throw new HttpsError("resource-exhausted", "The free Gemini limit has been reached. Try again later.");
    throw new HttpsError("unavailable", "The online assistant is unavailable. Local app help still works.");
  }
});
