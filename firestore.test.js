const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_efis_01";
const BOB_UID = "bob_efis_02";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validAuditPayload(userId, nowOffsetMs = 5000) {
  const ts = new Date(Date.now() - nowOffsetMs);
  return {
    userId,
    fixtureId: "701234",
    competitionId: "eng_1",
    competitionName: "Premier League",
    homeTeam: "Arsenal",
    awayTeam: "Liverpool",
    kickoffIso: "2026-12-31T20:00:00Z",
    modelVersion: "EFIS-v1.0-hybrid",
    probHome: 0.44,
    probDraw: 0.27,
    probAway: 0.29,
    expectedHomeGoals: 1.62,
    expectedAwayGoals: 1.31,
    bttsProb: 0.58,
    over25Prob: 0.54,
    confidenceTier: "MEDIUM",
    disagreementScore: 0.08,
    inputSnapshot: "N=18 home / N=18 away; Elo diff +42; Poisson+DC+Biv+Bayes+MC",
    status: "PENDING",
    createdAt: ts,
    updatedAt: ts,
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
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  if (testEnv) await testEnv.clearFirestore();
});

test("Unauthenticated user cannot read or write prediction audits, watchlist, or preferences", async () => {
  const db = testEnv.unauthenticatedContext().firestore();
  await assertFails(db.collection("users").doc(ALICE_UID).collection("prediction_audits").get());
  await assertFails(db.collection("users").doc(ALICE_UID).collection("prediction_audits").doc("a1").set(validAuditPayload(ALICE_UID)));
  await assertFails(db.collection("users").doc(ALICE_UID).collection("watchlist").get());
  await assertFails(db.collection("users").doc(ALICE_UID).collection("preferences").doc("default").get());
});

test("Cross-user isolation blocks Bob from reading or modifying Alice data", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("prediction_audits").doc("audit_1").set(validAuditPayload(ALICE_UID))
  );
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("prediction_audits").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("prediction_audits").doc("audit_1").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("prediction_audits").doc("audit_1").delete());
});

test("Prediction audit enforces Engine H immutability: AI explanation once, settlement once, then locked forever", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const ref = aliceDb.collection("users").doc(ALICE_UID).collection("prediction_audits").doc("audit_immutable");
  await assertSucceeds(ref.set(validAuditPayload(ALICE_UID)));

  // Reject ghost field or @DocumentId 'id' inside doc body
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("prediction_audits").doc("audit_bad").set({
      ...validAuditPayload(ALICE_UID),
      id: "audit_bad",
    })
  );

  // Reject tampering original probabilities while PENDING
  await assertFails(ref.update({ probHome: 0.99, updatedAt: new Date(Date.now() - 1000) }));

  // Allow attaching initial AI explanation while PENDING
  await assertSucceeds(
    ref.update({ aiExplanation: "Grounded Poisson & Elo rationale.", updatedAt: new Date(Date.now() - 2000) })
  );

  // Reject overwriting AI explanation once attached
  await assertFails(
    ref.update({ aiExplanation: "Overwritten narrative", updatedAt: new Date(Date.now() - 1000) })
  );

  // Allow settling into terminal AUDITED state with verified metrics
  const settledAt = new Date(Date.now() - 500);
  await assertSucceeds(
    ref.update({
      status: "AUDITED",
      actualHomeScore: 2,
      actualAwayScore: 1,
      actualOutcome: "HOME",
      brierScore: 0.4706,
      logLoss: 0.8209,
      predictionError: "CORRECT",
      auditedAt: settledAt,
      updatedAt: settledAt,
    })
  );

  // Terminal state lock: ANY update or delete after AUDITED MUST fail!
  await assertFails(ref.update({ actualHomeScore: 5, updatedAt: new Date(Date.now() - 100) }));
  await assertFails(ref.update({ status: "PENDING", updatedAt: new Date(Date.now() - 100) }));
  await assertFails(ref.delete());
});

test("Future timestamp and out-of-range probability payloads are rejected", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const futurePayload = validAuditPayload(ALICE_UID);
  futurePayload.createdAt = new Date(Date.now() + 60000);
  futurePayload.updatedAt = new Date(Date.now() + 60000);
  await assertFails(aliceDb.collection("users").doc(ALICE_UID).collection("prediction_audits").doc("future_ts").set(futurePayload));

  const badProb = validAuditPayload(ALICE_UID);
  badProb.probHome = 1.5;
  await assertFails(aliceDb.collection("users").doc(ALICE_UID).collection("prediction_audits").doc("bad_prob").set(badProb));
});

test("Watchlist and Preferences CRUD respect owner isolation and field bounds", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const ts = new Date(Date.now() - 2000);
  const watchRef = aliceDb.collection("users").doc(ALICE_UID).collection("watchlist").doc("team_arsenal");
  await assertSucceeds(watchRef.set({
    userId: ALICE_UID,
    teamName: "Arsenal",
    competitionId: "eng.1",
    competitionName: "Premier League",
    createdAt: ts,
    updatedAt: ts,
  }));
  await assertSucceeds(watchRef.update({ teamName: "Arsenal FC", updatedAt: new Date(Date.now() - 500) }));
  await assertSucceeds(watchRef.delete());

  const prefRef = aliceDb.collection("users").doc(ALICE_UID).collection("preferences").doc("default");
  await assertSucceeds(prefRef.set({
    userId: ALICE_UID,
    darkTheme: true,
    preferredRegion: "ALL",
    defaultModelEngine: "ENSEMBLE",
    monteCarloIterations: 5000,
    createdAt: ts,
    updatedAt: ts,
  }));
  await assertFails(prefRef.update({ monteCarloIterations: 999999, updatedAt: new Date(Date.now() - 500) }));
  await assertSucceeds(prefRef.update({ darkTheme: false, updatedAt: new Date(Date.now() - 500) }));
});
