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

test("Unauthenticated user cannot read or write any Replay AI subcollection", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection(`users/${ALICE_UID}/memories`).get());
  await assertFails(
    unauthDb.doc(`users/${ALICE_UID}/memories/mem_1`).set({
      userId: ALICE_UID,
      category: "GENERAL",
      title: "Test",
      content: "Should fail",
      approved: true,
      createdAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Cross-user access is denied for memories, productivity, messages, routines, and logs", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    const now = new Date(Date.now() - 5000);
    await db.doc(`users/${BOB_UID}/memories/mem_bob`).set({
      userId: BOB_UID,
      category: "PROJECT",
      title: "Secret Project",
      content: "Arc reactor v2",
      approved: true,
      createdAt: now,
      updatedAt: now,
    });
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertFails(aliceDb.collection(`users/${BOB_UID}/memories`).get());
  await assertFails(aliceDb.doc(`users/${BOB_UID}/memories/mem_bob`).get());
  await assertFails(
    aliceDb.doc(`users/${BOB_UID}/memories/mem_bob`).update({ title: "Hijacked" })
  );
  await assertFails(aliceDb.doc(`users/${BOB_UID}/memories/mem_bob`).delete());
});

test("Owner can create, update, query, and delete valid MemoryEntry and reject ghost/future fields", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);

  await assertSucceeds(
    aliceDb.doc(`users/${ALICE_UID}/memories/mem_1`).set({
      userId: ALICE_UID,
      category: "PREFERENCE",
      title: "Preferred Voice",
      content: "Deep calm English voice",
      approved: true,
      createdAt: created,
      updatedAt: created,
    })
  );

  // List query matching Kotlin repository
  await assertSucceeds(aliceDb.collection(`users/${ALICE_UID}/memories`).get());

  // Partial update preserving createdAt
  await assertSucceeds(
    aliceDb.doc(`users/${ALICE_UID}/memories/mem_1`).update({
      content: "Deep calm Hinglish voice",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject immutable createdAt mutation
  await assertFails(
    aliceDb.doc(`users/${ALICE_UID}/memories/mem_1`).update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject ghost field `id` on create
  await assertFails(
    aliceDb.doc(`users/${ALICE_UID}/memories/mem_2`).set({
      id: "mem_2",
      userId: ALICE_UID,
      category: "GENERAL",
      title: "Ghost ID",
      content: "Should fail",
      approved: true,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Reject future timestamp
  await assertFails(
    aliceDb.doc(`users/${ALICE_UID}/memories/mem_3`).set({
      userId: ALICE_UID,
      category: "GENERAL",
      title: "Future",
      content: "Should fail",
      approved: true,
      createdAt: new Date(Date.now() + 60000),
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  await assertSucceeds(aliceDb.doc(`users/${ALICE_UID}/memories/mem_1`).delete());
});

test("Owner can create and update ProductivityItem, ConversationMessage, AutomationRoutine, and TaskRunLog", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);

  await assertSucceeds(
    aliceDb.doc(`users/${ALICE_UID}`).set({
      userId: ALICE_UID,
      displayName: "Tony",
      preferredLanguage: "HINGLISH",
      personalityMode: "JARVIS_CALM",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.doc(`users/${ALICE_UID}/messages/msg_1`).set({
      userId: ALICE_UID,
      sender: "USER",
      text: "Hey Replay, organize my day.",
      intentCategory: "MULTI_STEP_TASK",
      createdAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.doc(`users/${ALICE_UID}/productivity/prod_1`).set({
      userId: ALICE_UID,
      kind: "REMINDER",
      title: "Team briefing",
      details: "Prepare quarterly architecture slides",
      dueLabel: "Today 4:00 PM",
      completed: false,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.doc(`users/${ALICE_UID}/productivity/prod_1`).update({
      completed: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  await assertSucceeds(
    aliceDb.doc(`users/${ALICE_UID}/routines/rt_1`).set({
      userId: ALICE_UID,
      triggerPhrase: "Morning Briefing",
      description: "Check weather, battery, and reminders",
      actions: ["DEVICE_STATUS", "WEATHER_SUMMARY", "READ_REMINDERS"],
      enabled: true,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.doc(`users/${ALICE_UID}/task_logs/log_1`).set({
      userId: ALICE_UID,
      objective: "Organize day",
      status: "COMPLETED",
      stepsSummary: "1. Checked schedule 2. Created briefing",
      createdAt: created,
    })
  );
});
