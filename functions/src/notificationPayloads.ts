import type { BatchResponse } from "firebase-admin/messaging";

// Kept free of firebase-functions imports so Jest can load these helpers directly.

/**
 * Notification types (design doc 3.3.6.a). The app turns each into cover wording such as
 * "New deal found!", so a push carries only one of these words and never any content.
 */
export const NotificationType = {
  NEW_MESSAGE: "new_message",
  ALERT_ACKNOWLEDGED: "alert_acknowledged",
  /** A survivor the recipient supports raised an alert (12.3). */
  ALERT_RAISED: "alert_raised",
  /** The survivor cancelled an alert as a false alarm (15.2). */
  ALERT_CANCELLED: "alert_cancelled",
} as const;

/** Everyone in the conversation except the sender, without duplicates. */
export function recipientsOf(members: unknown, senderUid: string): string[] {
  if (!Array.isArray(members)) return [];
  const uids = members.filter((uid): uid is string => typeof uid === "string" && uid.length > 0);
  return [...new Set(uids)].filter((uid) => uid !== senderUid);
}

/** The data-only FCM payload: no notification block, so the app builds the visible text itself. */
export function pushPayload(type: string): { data: { type: string }; android: { priority: "high" } } {
  return { data: { type }, android: { priority: "high" } };
}

/** Tokens FCM says will never work again, so their device documents can be deleted. */
export function deadTokens(tokens: string[], response: BatchResponse): string[] {
  const permanent = new Set([
    "messaging/registration-token-not-registered",
    "messaging/invalid-registration-token",
  ]);
  return response.responses.flatMap((result, index) =>
    !result.success && result.error && permanent.has(result.error.code) ? [tokens[index]] : [],
  );
}
