const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const HOST_UID = "host_alice_123";
const GUEST_UID = "guest_bob_456";
const OUTSIDER_UID = "outsider_eve_789";
const EVENT_CODE = "SNAP27";
const PHOTO_ID = "9998234567890_abc123";
const SAMPLE_THUMB = "data_sample_base64_thumbnail_payload_bytes_12345";
const SAMPLE_FULL = "data_sample_base64_full_resolution_payload_bytes_1234567890";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function pastDate(offsetMs = 5000) {
  return new Date(Date.now() - offsetMs);
}

function makeEventPayload(overrides = {}) {
  const ts = pastDate(10000);
  return {
    eventCode: EVENT_CODE,
    title: "Midnight Rooftop Roll",
    hostUid: HOST_UID,
    hostName: "Alice",
    hostPinHash: "a665a45920422f9d417e4867efdc4fb8a04a1f3fff1fa07e998e86f7f7a27ae3",
    maxShotsPerGuest: 27,
    revealMode: "INSTANT",
    revealAtEpochMs: 0,
    totalPhotosCount: 0,
    createdAt: ts,
    updatedAt: ts,
    ...overrides,
  };
}

function makeGuestPayload(uid, overrides = {}) {
  const ts = pastDate(8000);
  return {
    guestUid: uid,
    eventCode: EVENT_CODE,
    hostUid: HOST_UID,
    nickname: uid === HOST_UID ? "Alice" : "Bob",
    shotsTaken: 0,
    maxShots: 27,
    createdAt: ts,
    updatedAt: ts,
    ...overrides,
  };
}

function makePhotoPayload(uid, overrides = {}) {
  const ts = pastDate(5000);
  return {
    eventCode: EVENT_CODE,
    feedKey: `${EVENT_CODE}_VISIBLE`,
    guestUid: uid,
    hostUid: HOST_UID,
    guestName: "Bob",
    preset: "RUBY_NOIR",
    dateStampText: "26'12'15",
    shotNumber: 1,
    aspectRatio: 0.75,
    thumbBase64: SAMPLE_THUMB,
    likeCount: 0,
    hiddenByHost: false,
    createdAt: ts,
    updatedAt: ts,
    ...overrides,
  };
}

function makeFullResPayload(uid, overrides = {}) {
  return {
    eventCode: EVENT_CODE,
    guestUid: uid,
    hostUid: HOST_UID,
    fullBase64: SAMPLE_FULL,
    width: 1200,
    height: 1600,
    createdAt: pastDate(5000),
    ...overrides,
  };
}

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

async function seedEventAndGuest() {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("events").doc(EVENT_CODE).set(makeEventPayload());
    await db
      .collection("events")
      .doc(EVENT_CODE)
      .collection("guests")
      .doc(GUEST_UID)
      .set(makeGuestPayload(GUEST_UID));
    await db
      .collection("events")
      .doc(EVENT_CODE)
      .collection("guests")
      .doc(HOST_UID)
      .set(makeGuestPayload(HOST_UID));
  });
}

test("Unauthenticated users are blocked from reading or writing events and photos", async () => {
  await seedEventAndGuest();
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("events").doc(EVENT_CODE).get());
  await assertFails(unauthDb.collection("events").get());
  await assertFails(
    unauthDb
      .collection("events")
      .doc("NEW999")
      .set(makeEventPayload({ eventCode: "NEW999" }))
  );
  await assertFails(
    unauthDb
      .collection("events")
      .doc(EVENT_CODE)
      .collection("photos")
      .where("feedKey", "==", `${EVENT_CODE}_VISIBLE`)
      .get()
  );
});

test("Host can create event, update reveal settings, and cannot list all events", async () => {
  const hostDb = testEnv.authenticatedContext(HOST_UID).firestore();
  await assertSucceeds(
    hostDb.collection("events").doc(EVENT_CODE).set(makeEventPayload())
  );
  await assertFails(hostDb.collection("events").get());

  // Host toggles reveal mode
  await assertSucceeds(
    hostDb.collection("events").doc(EVENT_CODE).update({
      revealMode: "SCHEDULED",
      revealAtEpochMs: Date.now() + 3600000,
      updatedAt: pastDate(1000),
    })
  );

  // Reject ghost field / shadow update
  await assertFails(
    hostDb.collection("events").doc(EVENT_CODE).update({
      isVerified: true,
      updatedAt: pastDate(500),
    })
  );

  // Reject future timestamp
  await assertFails(
    hostDb.collection("events").doc(EVENT_CODE).update({
      title: "Tampered Time",
      updatedAt: new Date(Date.now() + 60000),
    })
  );
});

test("Guest can join event, record joinedEvent pass, and cannot hijack host config", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("events").doc(EVENT_CODE).set(makeEventPayload());
  });

  const guestDb = testEnv.authenticatedContext(GUEST_UID).firestore();
  await assertSucceeds(guestDb.collection("events").doc(EVENT_CODE).get());
  await assertSucceeds(
    guestDb
      .collection("events")
      .doc(EVENT_CODE)
      .collection("guests")
      .doc(GUEST_UID)
      .set(makeGuestPayload(GUEST_UID))
  );

  await assertSucceeds(
    guestDb
      .collection("users")
      .doc(GUEST_UID)
      .collection("joinedEvents")
      .doc(EVENT_CODE)
      .set({
        eventCode: EVENT_CODE,
        title: "Midnight Rooftop Roll",
        nickname: "Bob",
        role: "GUEST",
        createdAt: pastDate(4000),
        updatedAt: pastDate(4000),
      })
  );

  // Guest cannot modify event reveal mode
  await assertFails(
    guestDb.collection("events").doc(EVENT_CODE).update({
      revealMode: "SCHEDULED",
      updatedAt: pastDate(1000),
    })
  );

  // Cross-user isolation on /users/{uid}/joinedEvents
  const outsiderDb = testEnv.authenticatedContext(OUTSIDER_UID).firestore();
  await assertFails(
    outsiderDb
      .collection("users")
      .doc(GUEST_UID)
      .collection("joinedEvents")
      .get()
  );
});

test("Joined guest can check non-existent photoId, upload 4-doc batch, and query scoped gallery feeds", async () => {
  await seedEventAndGuest();
  const guestDb = testEnv.authenticatedContext(GUEST_UID).firestore();
  const outsiderDb = testEnv.authenticatedContext(OUTSIDER_UID).firestore();

  const eventRef = guestDb.collection("events").doc(EVENT_CODE);
  const photoRef = eventRef.collection("photos").doc(PHOTO_ID);
  const payloadRef = eventRef.collection("photoPayloads").doc(PHOTO_ID);
  const guestRef = eventRef.collection("guests").doc(GUEST_UID);

  // Mirror Kotlin uploadProcessedShot idempotency check on non-existent photoId
  await assertSucceeds(photoRef.get());
  // Outsider still cannot probe non-existent photoId
  await assertFails(
    outsiderDb.collection("events").doc(EVENT_CODE).collection("photos").doc(PHOTO_ID).get()
  );

  // Mirror Kotlin 4-operation WriteBatch (photo + payload + totalPhotosCount + shotsTaken)
  const uploadBatch = guestDb.batch();
  uploadBatch.set(photoRef, makePhotoPayload(GUEST_UID));
  uploadBatch.set(payloadRef, makeFullResPayload(GUEST_UID));
  uploadBatch.update(eventRef, { totalPhotosCount: 1, updatedAt: pastDate(1000) });
  uploadBatch.update(guestRef, { shotsTaken: 1, updatedAt: pastDate(1000) });
  await assertSucceeds(uploadBatch.commit());

  // Scoped Kotlin queries succeed
  await assertSucceeds(
    guestDb
      .collection("events")
      .doc(EVENT_CODE)
      .collection("photos")
      .where("feedKey", "==", `${EVENT_CODE}_VISIBLE`)
      .get()
  );
  await assertSucceeds(
    guestDb
      .collection("events")
      .doc(EVENT_CODE)
      .collection("photos")
      .where("guestUid", "==", GUEST_UID)
      .get()
  );

  // Unfiltered list on photos MUST fail
  await assertFails(
    guestDb.collection("events").doc(EVENT_CODE).collection("photos").get()
  );
  // Listing full-res payloads MUST fail
  await assertFails(
    guestDb.collection("events").doc(EVENT_CODE).collection("photoPayloads").get()
  );
  // Outsider cannot read full-res payload
  await assertFails(
    outsiderDb
      .collection("events")
      .doc(EVENT_CODE)
      .collection("photoPayloads")
      .doc(PHOTO_ID)
      .get()
  );
});

test("Atomic like batch succeeds and tampered likeCount without like doc fails", async () => {
  await seedEventAndGuest();
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx
      .firestore()
      .collection("events")
      .doc(EVENT_CODE)
      .collection("photos")
      .doc(PHOTO_ID)
      .set(makePhotoPayload(GUEST_UID));
  });

  const guestDb = testEnv.authenticatedContext(GUEST_UID).firestore();
  const photoRef = guestDb
    .collection("events")
    .doc(EVENT_CODE)
    .collection("photos")
    .doc(PHOTO_ID);
  const likeRef = photoRef.collection("likes").doc(GUEST_UID);
  const userLikeRef = guestDb
    .collection("users")
    .doc(GUEST_UID)
    .collection("eventLikes")
    .doc(PHOTO_ID);

  // Standalone likeCount tampering without creating like doc fails
  await assertFails(
    photoRef.update({ likeCount: 1, updatedAt: pastDate(1000) })
  );

  // Atomic batch like succeeds
  const likeBatch = guestDb.batch();
  likeBatch.set(likeRef, {
    guestUid: GUEST_UID,
    eventCode: EVENT_CODE,
    photoId: PHOTO_ID,
    createdAt: pastDate(1000),
  });
  likeBatch.set(userLikeRef, {
    eventCode: EVENT_CODE,
    photoId: PHOTO_ID,
    createdAt: pastDate(1000),
  });
  likeBatch.update(photoRef, {
    likeCount: 1,
    updatedAt: pastDate(1000),
  });
  await assertSucceeds(likeBatch.commit());

  // Atomic batch unlike succeeds
  const unlikeBatch = guestDb.batch();
  unlikeBatch.delete(likeRef);
  unlikeBatch.delete(userLikeRef);
  unlikeBatch.update(photoRef, {
    likeCount: 0,
    updatedAt: pastDate(500),
  });
  await assertSucceeds(unlikeBatch.commit());
});

test("Host can moderate (hide/restore) photos and list all event photos; guest cannot moderate", async () => {
  await seedEventAndGuest();
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx
      .firestore()
      .collection("events")
      .doc(EVENT_CODE)
      .collection("photos")
      .doc(PHOTO_ID)
      .set(makePhotoPayload(GUEST_UID));
  });

  const guestDb = testEnv.authenticatedContext(GUEST_UID).firestore();
  const hostDb = testEnv.authenticatedContext(HOST_UID).firestore();

  // Guest cannot hide photo
  await assertFails(
    guestDb
      .collection("events")
      .doc(EVENT_CODE)
      .collection("photos")
      .doc(PHOTO_ID)
      .update({
        hiddenByHost: true,
        feedKey: `${EVENT_CODE}_HIDDEN`,
        updatedAt: pastDate(1000),
      })
  );

  // Host can hide photo
  await assertSucceeds(
    hostDb
      .collection("events")
      .doc(EVENT_CODE)
      .collection("photos")
      .doc(PHOTO_ID)
      .update({
        hiddenByHost: true,
        feedKey: `${EVENT_CODE}_HIDDEN`,
        updatedAt: pastDate(1000),
      })
  );

  // Host can list all photos for moderation
  await assertSucceeds(
    hostDb
      .collection("events")
      .doc(EVENT_CODE)
      .collection("photos")
      .where("hostUid", "==", HOST_UID)
      .get()
  );

  // Host can list guests for event metrics
  await assertSucceeds(
    hostDb
      .collection("events")
      .doc(EVENT_CODE)
      .collection("guests")
      .where("hostUid", "==", HOST_UID)
      .get()
  );
});

test("Host can upload event start coverBase64 and guest can upload NO_FILTER shot", async () => {
  const hostDb = testEnv.authenticatedContext(HOST_UID).firestore();
  const guestDb = testEnv.authenticatedContext(GUEST_UID).firestore();

  await assertSucceeds(
    hostDb.collection("events").doc(EVENT_CODE).set(
      makeEventPayload({ coverBase64: SAMPLE_THUMB })
    )
  );
  await assertSucceeds(
    hostDb.collection("events").doc(EVENT_CODE).update({
      coverBase64: `${SAMPLE_THUMB}_updated`,
      updatedAt: pastDate(500),
    })
  );
  await assertSucceeds(
    guestDb.collection("events").doc(EVENT_CODE).collection("guests").doc(GUEST_UID).set(
      makeGuestPayload(GUEST_UID)
    )
  );
  await assertSucceeds(
    guestDb.collection("users").doc(GUEST_UID).collection("joinedEvents").doc(EVENT_CODE).set({
      eventCode: EVENT_CODE,
      title: "Midnight Rooftop Roll",
      nickname: "Bob",
      role: "GUEST",
      coverBase64: SAMPLE_THUMB,
      createdAt: pastDate(400),
      updatedAt: pastDate(400),
    })
  );

  // Guest cannot overwrite host's event cover photo
  await assertFails(
    guestDb.collection("events").doc(EVENT_CODE).update({
      coverBase64: "hijacked_cover",
      updatedAt: pastDate(300),
    })
  );

  // Guest can upload a NO_FILTER shot
  const eventRef = guestDb.collection("events").doc(EVENT_CODE);
  const photoRef = eventRef.collection("photos").doc(PHOTO_ID);
  const payloadRef = eventRef.collection("photoPayloads").doc(PHOTO_ID);
  const guestRef = eventRef.collection("guests").doc(GUEST_UID);
  const batch = guestDb.batch();
  batch.set(photoRef, makePhotoPayload(GUEST_UID, { preset: "NO_FILTER" }));
  batch.set(payloadRef, makeFullResPayload(GUEST_UID));
  batch.update(eventRef, { totalPhotosCount: 1, updatedAt: pastDate(200) });
  batch.update(guestRef, { shotsTaken: 1, updatedAt: pastDate(200) });
  await assertSucceeds(batch.commit());
});

test("User can save and read own preferences, while cross-user and invalid payloads are blocked", async () => {
  const hostDb = testEnv.authenticatedContext(HOST_UID).firestore();
  const guestDb = testEnv.authenticatedContext(GUEST_UID).firestore();
  const unauthDb = testEnv.unauthenticatedContext().firestore();

  const validPrefs = {
    language: "vi",
    themePreset: "MIDNIGHT_GOLD",
    customHue: 38,
    useCustomHue: false,
    glowIntensity: 0.42,
    imageVeilAlpha: 0.62,
    customBgBase64: "",
    defaultPreset: "WARM_GOLD",
    defaultFlashMode: "SCREEN_FLASH",
    dateStampEnabled: true,
    shutterSoundEnabled: false,
    defaultNickname: "Alice",
    lastEventCode: EVENT_CODE,
    updatedAt: pastDate(1000),
  };

  // Owner can save and read own settings doc
  await assertSucceeds(
    hostDb.collection("users").doc(HOST_UID).collection("preferences").doc("settings").set(validPrefs)
  );
  await assertSucceeds(
    hostDb.collection("users").doc(HOST_UID).collection("preferences").doc("settings").get()
  );

  // Unauthenticated and cross-user reads/writes are blocked
  await assertFails(
    unauthDb.collection("users").doc(HOST_UID).collection("preferences").doc("settings").get()
  );
  await assertFails(
    guestDb.collection("users").doc(HOST_UID).collection("preferences").doc("settings").get()
  );
  await assertFails(
    guestDb.collection("users").doc(HOST_UID).collection("preferences").doc("settings").set(validPrefs)
  );

  // Invalid docId, invalid enum, out-of-range glow, and future timestamp are blocked
  await assertFails(
    hostDb.collection("users").doc(HOST_UID).collection("preferences").doc("other").set(validPrefs)
  );
  await assertFails(
    hostDb.collection("users").doc(HOST_UID).collection("preferences").doc("settings").set({
      ...validPrefs,
      language: "fr",
    })
  );
  await assertFails(
    hostDb.collection("users").doc(HOST_UID).collection("preferences").doc("settings").set({
      ...validPrefs,
      glowIntensity: 2.0,
    })
  );
  await assertFails(
    hostDb.collection("users").doc(HOST_UID).collection("preferences").doc("settings").set({
      ...validPrefs,
      updatedAt: new Date(Date.now() + 60000),
    })
  );
});

test("Outsiders cannot like event photos and an account can host and join unlimited events", async () => {
  await seedEventAndGuest();
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx
      .firestore()
      .collection("events")
      .doc(EVENT_CODE)
      .collection("photos")
      .doc(PHOTO_ID)
      .set(makePhotoPayload(GUEST_UID));
  });

  // Outsider who has not joined the event cannot create a like document
  const outsiderDb = testEnv.authenticatedContext(OUTSIDER_UID).firestore();
  const outsiderBatch = outsiderDb.batch();
  const photoRef = outsiderDb.collection("events").doc(EVENT_CODE).collection("photos").doc(PHOTO_ID);
  outsiderBatch.set(photoRef.collection("likes").doc(OUTSIDER_UID), {
    guestUid: OUTSIDER_UID,
    eventCode: EVENT_CODE,
    photoId: PHOTO_ID,
    createdAt: pastDate(1000),
  });
  outsiderBatch.update(photoRef, { likeCount: 1, updatedAt: pastDate(1000) });
  await assertFails(outsiderBatch.commit());

  // One account can host many events and join many events with zero artificial cap
  const hostDb = testEnv.authenticatedContext(HOST_UID).firestore();
  const guestDb = testEnv.authenticatedContext(GUEST_UID).firestore();
  for (let i = 1; i <= 6; i++) {
    const code = `UNLIM${i}`;
    await assertSucceeds(
      hostDb.collection("events").doc(code).set(makeEventPayload({ eventCode: code, title: `Hosted Roll ${i}` }))
    );
    await assertSucceeds(
      hostDb.collection("events").doc(code).collection("guests").doc(HOST_UID).set(
        makeGuestPayload(HOST_UID, { eventCode: code })
      )
    );
    await assertSucceeds(
      hostDb.collection("users").doc(HOST_UID).collection("joinedEvents").doc(code).set({
        eventCode: code,
        title: `Hosted Roll ${i}`,
        nickname: "Alice",
        role: "HOST",
        createdAt: pastDate(2000),
        updatedAt: pastDate(2000),
      })
    );
    await assertSucceeds(
      guestDb.collection("events").doc(code).collection("guests").doc(GUEST_UID).set(
        makeGuestPayload(GUEST_UID, { eventCode: code })
      )
    );
    await assertSucceeds(
      guestDb.collection("users").doc(GUEST_UID).collection("joinedEvents").doc(code).set({
        eventCode: code,
        title: `Hosted Roll ${i}`,
        nickname: "Bob",
        role: "GUEST",
        createdAt: pastDate(1500),
        updatedAt: pastDate(1500),
      })
    );
  }
  const hostRolls = await assertSucceeds(hostDb.collection("users").doc(HOST_UID).collection("joinedEvents").get());
  const guestRolls = await assertSucceeds(guestDb.collection("users").doc(GUEST_UID).collection("joinedEvents").get());
  if (hostRolls.size !== 6 || guestRolls.size !== 6) {
    throw new Error(`Expected 6 hosted and 6 joined rolls, got ${hostRolls.size} and ${guestRolls.size}`);
  }
});

test("Single atomic WriteBatch creates event + host guest + joinedEvent in one roundtrip and blocks forged batches", async () => {
  const hostDb = testEnv.authenticatedContext(HOST_UID).firestore();
  const guestDb = testEnv.authenticatedContext(GUEST_UID).firestore();
  const code = "BATCH1";

  const createBatch = hostDb.batch();
  createBatch.set(hostDb.collection("events").doc(code), makeEventPayload({ eventCode: code, title: "Atomic Batch Party" }));
  createBatch.set(
    hostDb.collection("events").doc(code).collection("guests").doc(HOST_UID),
    makeGuestPayload(HOST_UID, { eventCode: code })
  );
  createBatch.set(
    hostDb.collection("users").doc(HOST_UID).collection("joinedEvents").doc(code),
    {
      eventCode: code,
      title: "Atomic Batch Party",
      nickname: "Alice",
      role: "HOST",
      createdAt: pastDate(2000),
      updatedAt: pastDate(2000),
    }
  );
  await assertSucceeds(createBatch.commit());

  // Guest joins in one atomic WriteBatch (guest doc + joinedEvents doc)
  const joinBatch = guestDb.batch();
  joinBatch.set(
    guestDb.collection("events").doc(code).collection("guests").doc(GUEST_UID),
    makeGuestPayload(GUEST_UID, { eventCode: code })
  );
  joinBatch.set(
    guestDb.collection("users").doc(GUEST_UID).collection("joinedEvents").doc(code),
    {
      eventCode: code,
      title: "Atomic Batch Party",
      nickname: "Bob",
      role: "GUEST",
      createdAt: pastDate(1500),
      updatedAt: pastDate(1500),
    }
  );
  await assertSucceeds(joinBatch.commit());

  // Forged batch creating guest + joinedEvent without an existing event must fail
  const forgedBatch = guestDb.batch();
  forgedBatch.set(
    guestDb.collection("events").doc("NOEVT1").collection("guests").doc(GUEST_UID),
    makeGuestPayload(GUEST_UID, { eventCode: "NOEVT1" })
  );
  forgedBatch.set(
    guestDb.collection("users").doc(GUEST_UID).collection("joinedEvents").doc("NOEVT1"),
    {
      eventCode: "NOEVT1",
      title: "Ghost Event",
      nickname: "Bob",
      role: "GUEST",
      createdAt: pastDate(1500),
      updatedAt: pastDate(1500),
    }
  );
  await assertFails(forgedBatch.commit());
});

test("Host can delete event roll even when photoPayload doc is missing, while non-host delete is blocked", async () => {
  await seedEventAndGuest();
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    // Seed a photo WITHOUT a matching photoPayloads doc to mirror partial upload / cleanup edge case
    await ctx
      .firestore()
      .collection("events")
      .doc(EVENT_CODE)
      .collection("photos")
      .doc(PHOTO_ID)
      .set(makePhotoPayload(GUEST_UID));
    await ctx
      .firestore()
      .collection("users")
      .doc(HOST_UID)
      .collection("joinedEvents")
      .doc(EVENT_CODE)
      .set({
        eventCode: EVENT_CODE,
        title: "Midnight Rooftop Roll",
        nickname: "Alice",
        role: "HOST",
        createdAt: pastDate(4000),
        updatedAt: pastDate(4000),
      });
  });

  const guestDb = testEnv.authenticatedContext(GUEST_UID).firestore();
  const hostDb = testEnv.authenticatedContext(HOST_UID).firestore();

  // Guest cannot delete an existing event owned by host
  await assertFails(guestDb.collection("events").doc(EVENT_CODE).delete());

  // Host batch-deletes photo + missing photoPayload doc cleanly
  const eventRef = hostDb.collection("events").doc(EVENT_CODE);
  const delBatch = hostDb.batch();
  delBatch.delete(eventRef.collection("photos").doc(PHOTO_ID));
  delBatch.delete(eventRef.collection("photoPayloads").doc(PHOTO_ID));
  await assertSucceeds(delBatch.commit());

  // Host deletes event doc and own joinedEvents doc cleanly
  await assertSucceeds(eventRef.delete());
  await assertSucceeds(
    hostDb.collection("users").doc(HOST_UID).collection("joinedEvents").doc(EVENT_CODE).delete()
  );
});

test("Cloud Storage URL-backed photo uploads, /users/{uid}/photos records, and strict validation", async () => {
  await seedEventAndGuest();
  const guestDb = testEnv.authenticatedContext(GUEST_UID).firestore();
  const outsiderDb = testEnv.authenticatedContext(OUTSIDER_UID).firestore();

  const thumbUrl = `https://firebasestorage.googleapis.com/v0/b/gen-lang-client-0551619199.firebasestorage.app/o/users%2F${GUEST_UID}%2Fevents%2F${EVENT_CODE}%2F${PHOTO_ID}_thumb.webp?alt=media`;
  const fullUrl = `https://firebasestorage.googleapis.com/v0/b/gen-lang-client-0551619199.firebasestorage.app/o/users%2F${GUEST_UID}%2Fevents%2F${EVENT_CODE}%2F${PHOTO_ID}_full.webp?alt=media`;
  const storagePath = `users/${GUEST_UID}/events/${EVENT_CODE}/${PHOTO_ID}_full.webp`;

  const eventRef = guestDb.collection("events").doc(EVENT_CODE);
  const photoRef = eventRef.collection("photos").doc(PHOTO_ID);
  const payloadRef = eventRef.collection("photoPayloads").doc(PHOTO_ID);
  const userPhotoRef = guestDb.collection("users").doc(GUEST_UID).collection("photos").doc(PHOTO_ID);
  const guestRef = eventRef.collection("guests").doc(GUEST_UID);

  // Valid 5-op atomic WriteBatch with Cloud Storage URLs (no Base64 payload needed)
  const batch = guestDb.batch();
  batch.set(photoRef, {
    eventCode: EVENT_CODE,
    feedKey: `${EVENT_CODE}_VISIBLE`,
    guestUid: GUEST_UID,
    hostUid: HOST_UID,
    guestName: "Bob",
    preset: "WARM_GOLD",
    dateStampText: "26'12'15",
    shotNumber: 1,
    aspectRatio: 0.75,
    thumbUrl,
    fullUrl,
    storagePath,
    mimeType: "image/webp",
    width: 960,
    height: 1280,
    byteSize: 284120,
    likeCount: 0,
    hiddenByHost: false,
    createdAt: pastDate(4000),
    updatedAt: pastDate(4000),
  });
  batch.set(payloadRef, {
    eventCode: EVENT_CODE,
    guestUid: GUEST_UID,
    hostUid: HOST_UID,
    fullUrl,
    storagePath,
    mimeType: "image/webp",
    byteSize: 284120,
    width: 960,
    height: 1280,
    createdAt: pastDate(4000),
  });
  batch.set(userPhotoRef, {
    photoId: PHOTO_ID,
    eventCode: EVENT_CODE,
    guestUid: GUEST_UID,
    preset: "WARM_GOLD",
    shotNumber: 1,
    fullUrl,
    thumbUrl,
    storagePath,
    mimeType: "image/webp",
    byteSize: 284120,
    width: 960,
    height: 1280,
    createdAt: pastDate(4000),
  });
  batch.update(eventRef, { totalPhotosCount: 1, updatedAt: pastDate(3000) });
  batch.update(guestRef, { shotsTaken: 1, updatedAt: pastDate(3000) });
  await assertSucceeds(batch.commit());

  // Guest can list own /users/{uid}/photos
  await assertSucceeds(guestDb.collection("users").doc(GUEST_UID).collection("photos").get());

  // Outsider cannot read or write Guest's /users/{uid}/photos
  await assertFails(outsiderDb.collection("users").doc(GUEST_UID).collection("photos").get());
  await assertFails(
    outsiderDb.collection("users").doc(GUEST_UID).collection("photos").doc("spoof_1").set({
      photoId: "spoof_1",
      eventCode: EVENT_CODE,
      fullUrl,
      thumbUrl,
      storagePath,
      mimeType: "image/webp",
      byteSize: 120000,
      width: 960,
      height: 1280,
      createdAt: pastDate(1000),
    })
  );

  // Oversized > 512000 bytes must fail
  await assertFails(
    guestDb.collection("users").doc(GUEST_UID).collection("photos").doc("oversized_1").set({
      photoId: "oversized_1",
      eventCode: EVENT_CODE,
      fullUrl,
      thumbUrl,
      storagePath,
      mimeType: "image/webp",
      byteSize: 600000,
      width: 960,
      height: 1280,
      createdAt: pastDate(1000),
    })
  );

  // Non-HTTPS or spoofed UID storagePath must fail
  await assertFails(
    guestDb.collection("users").doc(GUEST_UID).collection("photos").doc("badpath_1").set({
      photoId: "badpath_1",
      eventCode: EVENT_CODE,
      fullUrl: "http://insecure.example.com/photo.webp",
      thumbUrl,
      storagePath: `users/${OUTSIDER_UID}/events/${EVENT_CODE}/hack.webp`,
      mimeType: "image/webp",
      byteSize: 120000,
      width: 960,
      height: 1280,
      createdAt: pastDate(1000),
    })
  );
});

test("Zero-cost Firestore-native compressed upload (thumbBase64 + fullBase64 + user payloadPath) succeeds", async () => {
  await seedEventAndGuest();
  const guestDb = testEnv.authenticatedContext(GUEST_UID).firestore();

  const eventRef = guestDb.collection("events").doc(EVENT_CODE);
  const photoRef = eventRef.collection("photos").doc(PHOTO_ID);
  const payloadRef = eventRef.collection("photoPayloads").doc(PHOTO_ID);
  const userPhotoRef = guestDb.collection("users").doc(GUEST_UID).collection("photos").doc(PHOTO_ID);
  const guestRef = eventRef.collection("guests").doc(GUEST_UID);

  const batch = guestDb.batch();
  batch.set(photoRef, {
    eventCode: EVENT_CODE,
    feedKey: `${EVENT_CODE}_VISIBLE`,
    guestUid: GUEST_UID,
    hostUid: HOST_UID,
    guestName: "Bob",
    preset: "RUBY_NOIR",
    dateStampText: "26'12'15",
    shotNumber: 1,
    aspectRatio: 0.75,
    thumbBase64: SAMPLE_THUMB,
    mimeType: "image/webp",
    width: 960,
    height: 1280,
    byteSize: 210000,
    likeCount: 0,
    hiddenByHost: false,
    createdAt: pastDate(4000),
    updatedAt: pastDate(4000),
  });
  batch.set(payloadRef, {
    eventCode: EVENT_CODE,
    guestUid: GUEST_UID,
    hostUid: HOST_UID,
    fullBase64: SAMPLE_FULL,
    mimeType: "image/webp",
    byteSize: 210000,
    width: 960,
    height: 1280,
    createdAt: pastDate(4000),
  });
  batch.set(userPhotoRef, {
    photoId: PHOTO_ID,
    eventCode: EVENT_CODE,
    guestUid: GUEST_UID,
    hostUid: HOST_UID,
    preset: "RUBY_NOIR",
    shotNumber: 1,
    thumbBase64: SAMPLE_THUMB,
    payloadPath: `events/${EVENT_CODE}/photoPayloads/${PHOTO_ID}`,
    mimeType: "image/webp",
    byteSize: 210000,
    width: 960,
    height: 1280,
    createdAt: pastDate(4000),
  });
  batch.update(eventRef, { totalPhotosCount: 1, updatedAt: pastDate(3000) });
  batch.update(guestRef, { shotsTaken: 1, updatedAt: pastDate(3000) });
  await assertSucceeds(batch.commit());
});

test("Host can delete guest docs and full event tree; outsider cannot delete guest docs; guest can remove stale joinedEvents", async () => {
  await seedEventAndGuest();
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db
      .collection("events")
      .doc(EVENT_CODE)
      .collection("photos")
      .doc(PHOTO_ID)
      .set(makePhotoPayload(GUEST_UID));
    await db
      .collection("events")
      .doc(EVENT_CODE)
      .collection("photoPayloads")
      .doc(PHOTO_ID)
      .set(makeFullResPayload(GUEST_UID));
    await db
      .collection("users")
      .doc(GUEST_UID)
      .collection("joinedEvents")
      .doc(EVENT_CODE)
      .set({
        eventCode: EVENT_CODE,
        title: "Midnight Rooftop Roll",
        nickname: "Bob",
        role: "GUEST",
        createdAt: pastDate(4000),
        updatedAt: pastDate(4000),
      });
    await db
      .collection("users")
      .doc(HOST_UID)
      .collection("joinedEvents")
      .doc(EVENT_CODE)
      .set({
        eventCode: EVENT_CODE,
        title: "Midnight Rooftop Roll",
        nickname: "Alice",
        role: "HOST",
        createdAt: pastDate(4000),
        updatedAt: pastDate(4000),
      });
  });

  const hostDb = testEnv.authenticatedContext(HOST_UID).firestore();
  const guestDb = testEnv.authenticatedContext(GUEST_UID).firestore();
  const outsiderDb = testEnv.authenticatedContext(OUTSIDER_UID).firestore();
  const eventRef = hostDb.collection("events").doc(EVENT_CODE);

  // Outsider cannot delete existing guest doc
  await assertFails(
    outsiderDb.collection("events").doc(EVENT_CODE).collection("guests").doc(GUEST_UID).delete()
  );

  // Host can list and delete photos, payloads, guests, event doc, and own joinedEvents
  const delPhotoBatch = hostDb.batch();
  delPhotoBatch.delete(eventRef.collection("photos").doc(PHOTO_ID));
  delPhotoBatch.delete(eventRef.collection("photoPayloads").doc(PHOTO_ID));
  await assertSucceeds(delPhotoBatch.commit());

  const guestDocs = await assertSucceeds(
    eventRef.collection("guests").where("hostUid", "==", HOST_UID).get()
  );
  const delGuestBatch = hostDb.batch();
  guestDocs.forEach((docSnap) => delGuestBatch.delete(docSnap.ref));
  await assertSucceeds(delGuestBatch.commit());

  await assertSucceeds(eventRef.delete());
  await assertSucceeds(
    hostDb.collection("users").doc(HOST_UID).collection("joinedEvents").doc(EVENT_CODE).delete()
  );

  // Guest device automatically cleans up stale joinedEvents/{eventCode} after event deletion
  await assertSucceeds(
    guestDb.collection("users").doc(GUEST_UID).collection("joinedEvents").doc(EVENT_CODE).delete()
  );
});

test("Decoupled 3-doc core photo upload succeeds when counters are skipped and fails after event deletion", async () => {
  await seedEventAndGuest();
  const hostDb = testEnv.authenticatedContext(HOST_UID).firestore();
  const guestDb = testEnv.authenticatedContext(GUEST_UID).firestore();

  const eventRef = guestDb.collection("events").doc(EVENT_CODE);
  const photoRef = eventRef.collection("photos").doc(PHOTO_ID);
  const payloadRef = eventRef.collection("photoPayloads").doc(PHOTO_ID);
  const userPhotoRef = guestDb.collection("users").doc(GUEST_UID).collection("photos").doc(PHOTO_ID);

  // Core 3-doc upload without counter updates succeeds
  const coreBatch = guestDb.batch();
  coreBatch.set(photoRef, makePhotoPayload(GUEST_UID, { thumbBase64: SAMPLE_THUMB, mimeType: "image/webp", width: 960, height: 1280, byteSize: 210000 }));
  coreBatch.set(payloadRef, makeFullResPayload(GUEST_UID, { mimeType: "image/webp", byteSize: 210000 }));
  coreBatch.set(userPhotoRef, {
    photoId: PHOTO_ID,
    eventCode: EVENT_CODE,
    guestUid: GUEST_UID,
    hostUid: HOST_UID,
    preset: "RUBY_NOIR",
    shotNumber: 1,
    thumbBase64: SAMPLE_THUMB,
    payloadPath: `events/${EVENT_CODE}/photoPayloads/${PHOTO_ID}`,
    mimeType: "image/webp",
    byteSize: 210000,
    width: 960,
    height: 1280,
    createdAt: pastDate(4000),
  });
  await assertSucceeds(coreBatch.commit());

  // After host deletes event, subsequent core uploads from guest must fail
  await assertSucceeds(hostDb.collection("events").doc(EVENT_CODE).delete());
  const secondPhotoId = `${PHOTO_ID}_2`;
  const deletedBatch = guestDb.batch();
  deletedBatch.set(eventRef.collection("photos").doc(secondPhotoId), makePhotoPayload(GUEST_UID));
  deletedBatch.set(eventRef.collection("photoPayloads").doc(secondPhotoId), makeFullResPayload(GUEST_UID));
  deletedBatch.set(guestDb.collection("users").doc(GUEST_UID).collection("photos").doc(secondPhotoId), {
    photoId: secondPhotoId,
    eventCode: EVENT_CODE,
    guestUid: GUEST_UID,
    hostUid: HOST_UID,
    preset: "RUBY_NOIR",
    shotNumber: 2,
    thumbBase64: SAMPLE_THUMB,
    payloadPath: `events/${EVENT_CODE}/photoPayloads/${secondPhotoId}`,
    mimeType: "image/webp",
    byteSize: 210000,
    width: 960,
    height: 1280,
    createdAt: pastDate(3000),
  });
  await assertFails(deletedBatch.commit());
});

