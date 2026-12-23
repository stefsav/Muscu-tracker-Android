const admin = require("firebase-admin");

const INITIAL_LOOKBACK_MS = 5 * 60 * 1000;
const MAX_MULTICAST_TOKENS = 500;
const DB_URL = process.env.FIREBASE_DB_URL;
const SERVICE_ACCOUNT_JSON = process.env.SERVICE_ACCOUNT_JSON;

if (!DB_URL || !SERVICE_ACCOUNT_JSON) {
  throw new Error("FIREBASE_DB_URL and FIREBASE_SERVICE_ACCOUNT_JSON are required");
}

admin.initializeApp({
  credential: admin.credential.cert(JSON.parse(SERVICE_ACCOUNT_JSON)),
  databaseURL: DB_URL
});

const db = admin.database();

function messageIsAfterCursor(timestampMs, messageId, cursor) {
  return timestampMs > cursor.timestampMs ||
    (timestampMs === cursor.timestampMs && compareMessageIds(messageId, cursor.messageId) > 0);
}

function compareMessageIds(left, right) {
  return left < right ? -1 : left > right ? 1 : 0;
}

async function getCursor(path) {
  const ref = db.ref(`/fcm_notification_state/cursors/${path}`);
  const snapshot = await ref.get();
  if (snapshot.exists()) {
    const value = snapshot.val();
    return {
      ref,
      timestampMs: Number(value.timestampMs) || 0,
      messageId: String(value.messageId || "")
    };
  }

  const cursor = {
    timestampMs: Date.now() - INITIAL_LOOKBACK_MS,
    messageId: ""
  };
  await ref.set(cursor);
  return { ref, ...cursor };
}

function getTokenEntries(snapshot) {
  const entries = [];
  snapshot.forEach((child) => {
    const value = child.val();
    const token = typeof value === "string" ? value : value && value.token;
    if (token) {
      entries.push({ senderId: child.key, token });
    }
  });
  return entries;
}

function getNotificationBody(message) {
  const text = String(message.text || "").trim();
  const attachmentName = String(message.attachmentName || "").trim();
  if (text && attachmentName) return `${text} • ${attachmentName}`;
  if (text) return text;
  if (attachmentName) return `Fichier .FIT reçu : ${attachmentName}`;
  return "";
}

async function sendMessageNotification(message, messageId, isPrivate, tokenEntries) {
  const senderId = String(message.senderId || "");
  const author = String(message.author || "Membre");
  const body = getNotificationBody(message);
  if (!body) return;

  const targets = isPrivate
    ? tokenEntries.filter(
        (entry) => !entry.invalid && entry.senderId === String(message.recipientId || "")
      )
    : tokenEntries.filter((entry) => !entry.invalid && entry.senderId !== senderId);
  if (targets.length === 0) {
    console.log(`Aucun token cible pour ${isPrivate ? "MP" : "tchat"} ${messageId}`);
    return;
  }

  const openScreen = isPrivate ? "private_chat" : "chat";
  const channelId = isPrivate
    ? "muscu_tracker_private_chat_channel"
    : "muscu_tracker_chat_channel";
  const payload = {
    notification: {
      title: `${isPrivate ? "MP" : "Tchat"} • ${author}`,
      body
    },
    data: {
      senderId,
      author,
      text: String(message.text || ""),
      timestampMs: String(message.timestampMs || ""),
      open_screen: openScreen,
      chat_type: isPrivate ? "private" : "general",
      ...(message.attachmentName ? { attachmentName: String(message.attachmentName) } : {})
    },
    android: {
      priority: "high",
      notification: { channelId }
    }
  };

  for (let offset = 0; offset < targets.length; offset += MAX_MULTICAST_TOKENS) {
    const batch = targets.slice(offset, offset + MAX_MULTICAST_TOKENS);
    const result = await admin.messaging().sendEachForMulticast({
      ...payload,
      tokens: batch.map((entry) => entry.token)
    });
    console.log(
      `${isPrivate ? "MP" : "Tchat"} ${messageId}: ${result.successCount} envoyé(s), ${result.failureCount} échec(s)`
    );
    if (result.failureCount > 0) {
      let hasTransientFailure = false;
      for (const [index, response] of result.responses.entries()) {
        if (!response.success) {
          const senderId = batch[index].senderId;
          const code = response.error && response.error.code;
          if (
            code === "messaging/registration-token-not-registered" ||
            code === "messaging/invalid-registration-token"
          ) {
            await db.ref(`/fcm_tokens/${senderId}`).remove();
            batch[index].invalid = true;
          } else {
            hasTransientFailure = true;
            console.error(`Échec FCM pour ${senderId}:`, response.error);
          }
        }
      }
      if (hasTransientFailure) {
        throw new Error(`FCM delivery failed for message ${messageId}`);
      }
    }
  }
}

async function processMessageCollection({ path, cursorPath, isPrivate, tokenEntries }) {
  const cursor = await getCursor(cursorPath);
  const snapshot = await db.ref(path)
    .orderByChild("timestampMs")
    .startAt(cursor.timestampMs)
    .get();
  const messages = [];
  snapshot.forEach((child) => {
    const message = child.val();
    const timestampMs = Number(message && message.timestampMs);
    if (timestampMs > 0 && messageIsAfterCursor(timestampMs, child.key, cursor)) {
      messages.push({ id: child.key, message, timestampMs });
    }
  });

  messages.sort(
    (left, right) =>
      left.timestampMs - right.timestampMs || compareMessageIds(left.id, right.id)
  );

  for (const { id, message, timestampMs } of messages) {
    await sendMessageNotification(message, id, isPrivate, tokenEntries);
    await cursor.ref.set({ timestampMs, messageId: id });
  }
}

async function main() {
  const tokensSnapshot = await db.ref("/fcm_tokens").get();
  const tokenEntries = getTokenEntries(tokensSnapshot);

  await processMessageCollection({
    path: "/general_chat_messages",
    cursorPath: "general",
    isPrivate: false,
    tokenEntries
  });

  const threadsSnapshot = await db.ref("/private_chats").get();
  const threadIds = [];
  threadsSnapshot.forEach((threadSnapshot) => {
    threadIds.push(threadSnapshot.key);
  });
  for (const threadId of threadIds) {
    await processMessageCollection({
      path: `/private_chats/${threadId}/messages`,
      cursorPath: `private/${threadId}`,
      isPrivate: true,
      tokenEntries
    });
  }
}

main().catch((error) => {
  console.error(error);
  process.exitCode = 1;
});
