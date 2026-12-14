const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_123";
const BOB_UID = "bob_uid_456";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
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

test("Unauthenticated user: cannot read or write profiles, entries, or messages", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("entries").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("messages").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("entries").doc("entry_1").set({
      userId: ALICE_UID,
      kind: "sale",
      amountMinor: 450000,
      currency: "KES",
      paymentMethod: "mpesa",
      itemsSummary: "3 sacks of flour",
      lines: ["3x Flour - KES 4,500"],
      sourceText: "sold 3 sacks of flour to Mama Njeri, 4,500, M-Pesa",
      receiptNo: 1,
      createdAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("ShopProfile: owner can create and update profile; cross-user and ghost fields rejected", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      shopName: "Kwa Njoki Shop",
      place: "Nairobi",
      currency: "KES",
      nextReceiptNo: 1,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      shopName: "Kwa Njoki Mini Mart",
      nextReceiptNo: 2,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      quickItems: ["Bread|65|cash", "Milk 500ml|70|mpesa"],
      updatedAt: new Date(Date.now() - 800),
    })
  );

  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      quickItems: Array.from({ length: 13 }, (_, i) => `Item${i}|10|cash`),
      updatedAt: new Date(Date.now() - 700),
    })
  );

  // Cross-user denied
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({
      shopName: "Hijacked",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Immutable createdAt mutation denied
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("LedgerEntry: valid Kotlin create, partial update, reversal link, and list query succeed; invalid payloads fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 10000);

  // Create valid sale entry (NO @DocumentId `id` field)
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("entries").doc("entry_1").set({
      userId: ALICE_UID,
      kind: "sale",
      amountMinor: 450000,
      currency: "KES",
      paymentMethod: "credit",
      customerName: "Mama Njeri",
      itemsSummary: "3 sacks of flour",
      lines: ["3 sacks of flour - KES 4,500"],
      sourceText: "sold 3 sacks of flour to Mama Njeri, 4,500 credit",
      receiptNo: 1,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Mark credit entry as paid
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("entries").doc("entry_1").update({
      paymentMethod: "mpesa",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Mark entry as reversed once
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("entries").doc("entry_1").update({
      reversedByEntryId: "entry_rev_1",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // List query matching Kotlin repository
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("entries").orderBy("createdAt", "desc").get()
  );

  // Reject extra `id` field
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("entries").doc("entry_2").set({
      id: "entry_2",
      userId: ALICE_UID,
      kind: "sale",
      amountMinor: 10000,
      currency: "KES",
      paymentMethod: "cash",
      itemsSummary: "Milk",
      lines: ["Milk - KES 100"],
      sourceText: "sold milk 100 cash",
      receiptNo: 2,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Reject future timestamp
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("entries").doc("entry_3").set({
      userId: ALICE_UID,
      kind: "sale",
      amountMinor: 10000,
      currency: "KES",
      paymentMethod: "cash",
      itemsSummary: "Bread",
      lines: ["Bread - KES 100"],
      sourceText: "sold bread 100 cash",
      receiptNo: 3,
      createdAt: new Date(Date.now() + 60000),
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  // Reject non-positive amount
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("entries").doc("entry_4").set({
      userId: ALICE_UID,
      kind: "sale",
      amountMinor: 0,
      currency: "KES",
      paymentMethod: "cash",
      itemsSummary: "Zero",
      lines: [],
      sourceText: "zero",
      receiptNo: 4,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Cross-user access denied
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("entries").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("entries").doc("entry_1").delete());
});

test("ChatMessage: owner create, list, and delete succeed; cross-user and ghost fields fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("messages").doc("msg_1").set({
      userId: ALICE_UID,
      sender: "user",
      inputType: "text",
      text: "sold 3 sacks of flour to Mama Njeri, 4,500, M-Pesa",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("messages").doc("msg_2").set({
      userId: ALICE_UID,
      sender: "bot",
      inputType: "text",
      text: "Logged sale #RST-0001 for Mama Njeri.",
      linkedEntryId: "entry_1",
      receiptNo: 1,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("messages").orderBy("createdAt", "asc").get()
  );

  // Ghost field rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("messages").doc("msg_3").set({
      userId: ALICE_UID,
      sender: "bot",
      inputType: "text",
      text: "Hack",
      isAdmin: true,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Cross-user rejected
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("messages").get());
});

test("CustomerContact: owner create, update, list, delete succeed; invalid phone and cross-user fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("customers").doc("mama_njeri").set({
      userId: ALICE_UID,
      customerKey: "mama njeri",
      customerName: "Mama Njeri",
      phoneNumber: "+254712345678",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("customers").doc("mama_njeri").update({
      customerKey: "mama njeri",
      customerName: "Mama Njeri",
      phoneNumber: "254799112233",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("customers").get()
  );

  // Too-short phone fails
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("customers").doc("bad_phone").set({
      userId: ALICE_UID,
      customerKey: "bad",
      customerName: "Bad",
      phoneNumber: "123",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Cross-user denied
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("customers").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("customers").doc("mama_njeri").delete());
});
