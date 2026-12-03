const { describe, it, before, after, beforeEach } = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs");
const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds
} = require("@firebase/rules-unit-testing");

const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const EMULATOR_HOST = "127.0.0.1";
const EMULATOR_PORT = 8085;

let testEnv;

function validUserProfile(userId, now = new Date(Date.now() - 2000)) {
  return {
    userId,
    displayName: "أحمد",
    preferredPlayerName: "أحمد",
    soundStyle: "CLASSIC",
    createdAt: now,
    updatedAt: now
  };
}

function validMatchArchive(userId, now = new Date(Date.now() - 2000)) {
  return {
    userId,
    roomName: "مسابقة الأصدقاء",
    mode: "TEAMS",
    winnerName: "الفريق الأحمر",
    mvpName: "أحمد",
    playerCount: 4,
    targetThreshold: 10,
    topScoreUnits: 500,
    recapText: "ملخص المباراة",
    playedAtMs: 1700000000000,
    createdAt: now,
    updatedAt: now
  };
}

before(async () => {
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules: fs.readFileSync("firestore.rules", "utf8"),
      host: EMULATOR_HOST,
      port: EMULATOR_PORT
    }
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  await testEnv.clearFirestore();
});

describe("Mentem Vs Firestore Security Rules", () => {
  it("denies all unauthenticated reads and writes", async () => {
    const unauthDb = testEnv.unauthenticatedContext().firestore();
    await assertFails(unauthDb.collection("users").doc("alice_123").get());
    await assertFails(
      unauthDb.collection("users").doc("alice_123").set(validUserProfile("alice_123"))
    );
    await assertFails(
      unauthDb.collection("users").doc("alice_123").collection("match_history").get()
    );
    await assertFails(
      unauthDb
        .collection("users")
        .doc("alice_123")
        .collection("match_history")
        .doc("m_100")
        .set(validMatchArchive("alice_123"))
    );
    await assertFails(unauthDb.collection("unrelated").doc("doc1").set({ ok: true }));
  });

  it("allows owner CRUD on UserProfile and denies listing /users collection", async () => {
    const aliceDb = testEnv.authenticatedContext("alice_123").firestore();
    const profileRef = aliceDb.collection("users").doc("alice_123");

    await assertSucceeds(profileRef.set(validUserProfile("alice_123")));
    await assertSucceeds(profileRef.get());
    await assertFails(aliceDb.collection("users").get());

    await assertSucceeds(
      profileRef.update({
        preferredPlayerName: "القائد",
        soundStyle: "HORN",
        updatedAt: new Date(Date.now() - 500)
      })
    );

    await assertSucceeds(profileRef.delete());
  });

  it("denies cross-user access on both UserProfile and match_history", async () => {
    await testEnv.withSecurityRulesDisabled(async (context) => {
      const db = context.firestore();
      await db.collection("users").doc("alice_123").set(validUserProfile("alice_123"));
      await db
        .collection("users")
        .doc("alice_123")
        .collection("match_history")
        .doc("m_101")
        .set(validMatchArchive("alice_123"));
    });

    const bobDb = testEnv.authenticatedContext("bob_456").firestore();
    const aliceProfileRef = bobDb.collection("users").doc("alice_123");
    const aliceMatchRef = aliceProfileRef.collection("match_history").doc("m_101");

    await assertFails(aliceProfileRef.get());
    await assertFails(aliceProfileRef.update({ displayName: "Hacked" }));
    await assertFails(aliceProfileRef.delete());

    await assertFails(aliceProfileRef.collection("match_history").get());
    await assertFails(aliceMatchRef.get());
    await assertFails(
      aliceProfileRef
        .collection("match_history")
        .doc("m_102")
        .set(validMatchArchive("bob_456"))
    );
    await assertFails(aliceMatchRef.update({ roomName: "Hacked" }));
    await assertFails(aliceMatchRef.delete());
  });

  it("allows owner CRUD and empty-collection listing on match_history", async () => {
    const aliceDb = testEnv.authenticatedContext("alice_123").firestore();
    const historyCol = aliceDb.collection("users").doc("alice_123").collection("match_history");

    // Empty subcollection list must succeed (no existing() dependency)
    await assertSucceeds(historyCol.get());

    const matchRef = historyCol.doc("m_2025");
    await assertSucceeds(matchRef.set(validMatchArchive("alice_123")));
    await assertSucceeds(matchRef.get());
    await assertSucceeds(historyCol.get());

    await assertSucceeds(
      matchRef.update({
        winnerName: "الفريق الأزرق",
        topScoreUnits: 1200,
        updatedAt: new Date(Date.now() - 500)
      })
    );
    await assertSucceeds(matchRef.delete());
  });

  it("enforces field schemas, immutability, timestamps, enums, and document ID format", async () => {
    const aliceDb = testEnv.authenticatedContext("alice_123").firestore();
    const profileRef = aliceDb.collection("users").doc("alice_123");
    const historyCol = profileRef.collection("match_history");

    // Reject @DocumentId 'id' leakage or unknown fields
    await assertFails(
      profileRef.set({
        ...validUserProfile("alice_123"),
        id: "alice_123"
      })
    );
    await assertFails(
      profileRef.set({
        ...validUserProfile("alice_123"),
        extraAdminFlag: true
      })
    );

    // Reject invalid soundStyle enum
    await assertFails(
      profileRef.set({
        ...validUserProfile("alice_123"),
        soundStyle: "INVALID_SOUND"
      })
    );

    // Reject future timestamp
    await assertFails(
      profileRef.set(validUserProfile("alice_123", new Date(Date.now() + 60_000)))
    );

    // Valid profile create, then reject mutating immutable userId or createdAt
    const createdAt = new Date(Date.now() - 5000);
    await assertSucceeds(profileRef.set(validUserProfile("alice_123", createdAt)));
    await assertFails(
      profileRef.update({
        userId: "bob_456",
        updatedAt: new Date(Date.now() - 1000)
      })
    );
    await assertFails(
      profileRef.update({
        createdAt: new Date(Date.now() - 1000),
        updatedAt: new Date(Date.now() - 500)
      })
    );

    // Reject invalid doc ID containing '.' or '$'
    await assertFails(
      historyCol.doc("bad.id").set(validMatchArchive("alice_123"))
    );

    // Reject out-of-range integer & invalid mode on match_history
    await assertFails(
      historyCol.doc("m_bad1").set({
        ...validMatchArchive("alice_123"),
        mode: "ROYAL"
      })
    );
    await assertFails(
      historyCol.doc("m_bad2").set({
        ...validMatchArchive("alice_123"),
        playerCount: 500
      })
    );
    await assertFails(
      historyCol.doc("m_bad3").set({
        ...validMatchArchive("alice_123"),
        id: "m_bad3"
      })
    );
  });
});
