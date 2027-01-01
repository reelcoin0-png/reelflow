const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_123";
const BOB_UID = "bob_456";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validProfilePayload(uid, now) {
  return {
    userId: uid,
    email: "creator@example.com",
    displayName: "Alice Creator",
    googleConnected: true,
    youtubeConnected: false,
    instagramConnected: false,
    automationEnabled: false,
    automationPaused: false,
    manualApprovalRequired: true,
    defaultPrivacy: "private",
    defaultCategoryId: "22",
    lastActivityMessage: "Google account connected.",
    lastActivityAt: now,
    createdAt: now,
    updatedAt: now,
  };
}

function validVideoPayload(uid, now) {
  return {
    userId: uid,
    title: "Morning Coffee Pour",
    source: "LOCAL_DEVICE",
    creatorName: "Alice Creator",
    category: "Entertainment",
    language: "English",
    durationSeconds: 32,
    viewCount: 0,
    likeCount: 0,
    permissionStatus: "OWNED_CONFIRMED",
    ownershipConfirmed: true,
    hasThirdPartyMusic: false,
    hasThirdPartyFootage: false,
    licenseNotes: "Shot by creator",
    status: "DISCOVERED",
    aiTopic: "",
    aiCategory: "",
    aiLanguage: "",
    aiQualityScore: 0,
    aiSuitability: "",
    aiDuplicateRisk: "",
    aiCopyrightRisk: "",
    aiAudioSummary: "",
    aiAnalysisNotes: "",
    generatedTitle: "",
    generatedDescription: "",
    generatedHashtags: "",
    generatedKeywords: "",
    generatedCategory: "",
    youtubePrivacy: "private",
    youtubeVideoId: "",
    uploadProgress: 0,
    errorMessage: "",
    discoveredAt: now,
    createdAt: now,
    updatedAt: now,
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

test("Unauthenticated user cannot read or write any collection", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  const now = new Date(Date.now() - 2000);
  await assertFails(unauth.collection("users").doc(ALICE_UID).get());
  await assertFails(
    unauth.collection("users").doc(ALICE_UID).set(validProfilePayload(ALICE_UID, now))
  );
  await assertFails(
    unauth.collection("users").doc(ALICE_UID).collection("videos").get()
  );
});

test("Owner can create, update profile; cross-user denied", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 5000);

  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).set(validProfilePayload(ALICE_UID, now))
  );
  await assertSucceeds(alice.collection("users").doc(ALICE_UID).get());
  await assertFails(bob.collection("users").doc(ALICE_UID).get());
  await assertFails(
    alice.collection("users").doc(ALICE_UID).update({
      automationEnabled: true,
      updatedAt: new Date(Date.now() - 1000),
      createdAt: new Date(Date.now() - 500),
    })
  );
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).update({
      automationEnabled: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Owner video pipeline create, update, list, terminal UPLOADED lock", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 5000);

  const ref = alice.collection("users").doc(ALICE_UID).collection("videos").doc("vid_1");
  await assertSucceeds(ref.set(validVideoPayload(ALICE_UID, now)));

  // Shadow field rejected
  await assertFails(
    alice
      .collection("users")
      .doc(ALICE_UID)
      .collection("videos")
      .doc("vid_bad")
      .set({ ...validVideoPayload(ALICE_UID, now), id: "vid_bad" })
  );

  // List matches Kotlin query orderBy createdAt desc
  await assertSucceeds(
    alice
      .collection("users")
      .doc(ALICE_UID)
      .collection("videos")
      .orderBy("createdAt", "desc")
      .get()
  );
  await assertFails(
    bob.collection("users").doc(ALICE_UID).collection("videos").get()
  );

  // Mark UPLOADED terminal state
  await assertSucceeds(
    ref.update({
      status: "UPLOADED",
      youtubeVideoId: "abc123XYZ",
      uploadProgress: 100,
      uploadedAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Subsequent mutation blocked after UPLOADED
  await assertFails(
    ref.update({
      title: "Tampered",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Automation logs are append-only per owner", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const now = new Date(Date.now() - 2000);
  const logRef = alice.collection("users").doc(ALICE_UID).collection("logs").doc("log_1");

  await assertSucceeds(
    logRef.set({
      userId: ALICE_UID,
      eventType: "AI_ANALYZED",
      message: "Analysis complete",
      severity: "SUCCESS",
      videoTitle: "Morning Coffee Pour",
      createdAt: now,
    })
  );
  await assertFails(logRef.update({ message: "Edited" }));
  await assertSucceeds(logRef.delete());
});
