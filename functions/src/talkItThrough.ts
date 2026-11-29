import { createHash } from "node:crypto";
import { getFirestore } from "firebase-admin/firestore";
import { defineSecret } from "firebase-functions/params";
import { HttpsError, onCall } from "firebase-functions/https";
import { generateTalkReply, nextTalkQuota, parseTalkInput } from "./talkItThroughCore";

const groqKey = defineSecret("GROQ_API_KEY");

/** Authenticated, bounded, stateless proxy for "Talk it through". No chat text is stored or logged. */
export const talkItThrough = onCall({
  secrets: [groqKey], minInstances: 0, maxInstances: 2, concurrency: 1,
  cpu: "gcf_gen1", memory: "256MiB", timeoutSeconds: 30,
}, async request => {
  if (!request.auth) throw new HttpsError("unauthenticated", "Sign in to use Talk it through.");
  let turns;
  try { turns = parseTalkInput(request.data); }
  catch (error) {
    if (error instanceof Error && error.message === "personal-information") {
      throw new HttpsError("invalid-argument", "Please leave out names, addresses, phone numbers and other identifying details.");
    }
    throw new HttpsError("invalid-argument", "That message could not be sent.");
  }
  const now = Date.now();
  const day = new Date(now).toISOString().slice(0, 10);
  const uidHash = createHash("sha256").update(request.auth.uid).digest("hex");
  const db = getFirestore();
  const userRef = db.doc(`talkQuota/${day}/users/${uidHash}`);
  const totalRef = db.doc(`talkQuota/${day}`);
  try {
    await db.runTransaction(async tx => {
      const [user, total] = await Promise.all([tx.get(userRef), tx.get(totalRef)]);
      const next = nextTalkQuota(user.data() ?? {}, total.data() ?? {}, now);
      tx.set(userRef, next.user);
      tx.set(totalRef, next.total);
    });
  } catch (error) {
    if (error instanceof Error && error.message === "quota-exceeded") {
      throw new HttpsError("resource-exhausted", "Talk it through has reached its free-use limit. Try again later.");
    }
    throw new HttpsError("unavailable", "Talk it through is unavailable. The offline guide still works.");
  }
  try {
    return { text: await generateTalkReply(turns, groqKey.value()) };
  } catch (error) {
    if (error instanceof Error && error.message === "quota-exceeded") {
      throw new HttpsError("resource-exhausted", "Talk it through has reached its free-use limit. Try again later.");
    }
    throw new HttpsError("unavailable", "Talk it through is unavailable. The offline guide still works.");
  }
});
