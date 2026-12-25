const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");
const {
  initializeTestEnvironment,
  assertSucceeds,
  assertFails,
} = require("@firebase/rules-unit-testing");
const {
  doc,
  getDoc,
  getDocs,
  collection,
  setDoc,
  updateDoc,
  deleteDoc,
  serverTimestamp,
} = require("firebase/firestore");

const PROJECT_ID = "gen-lang-client-0728145388";
const firebaseConfig = JSON.parse(fs.readFileSync("firebase.json", "utf8"));
const DATABASE_ID =
  process.env.FIRESTORE_DATABASE_ID ||
  firebaseConfig.firestore?.[0]?.database ||
  "(default)";

let testEnv;

before(async () => {
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      databaseId: DATABASE_ID,
      rules: fs.readFileSync("firestore.rules", "utf8"),
      host: "127.0.0.1",
      port: 8085,
    },
  });
});

after(async () => {
  await testEnv.cleanup();
});

beforeEach(async () => {
  await testEnv.clearFirestore();
});

function validFreeUserPayload(uid, providerId = "google.com") {
  return {
    userId: uid,
    email: `${uid}@example.com`,
    displayName: `User ${uid}`,
    providerId,
    premiumActive: false,
    premiumTier: "free",
    premiumSource: "none",
    createdAt: serverTimestamp(),
    updatedAt: serverTimestamp(),
  };
}

test("unauthenticated client cannot read or write /users", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore(DATABASE_ID);
  await assertFails(getDoc(doc(unauthDb, "users", "user-1")));
  await assertFails(getDocs(collection(unauthDb, "users")));
  await assertFails(setDoc(doc(unauthDb, "users", "user-1"), validFreeUserPayload("user-1")));
});

test("owner can create own free user record and read it, but cannot list all users", async () => {
  const aliceDb = testEnv.authenticatedContext("alice", {
    email: "alice@example.com",
    email_verified: true,
  }).firestore(DATABASE_ID);

  await assertSucceeds(setDoc(doc(aliceDb, "users", "alice"), validFreeUserPayload("alice", "microsoft.com")));
  await assertSucceeds(getDoc(doc(aliceDb, "users", "alice")));
  await assertFails(getDocs(collection(aliceDb, "users")));
});

test("owner cannot self-grant premiumActive=true on create or update", async () => {
  const aliceDb = testEnv.authenticatedContext("alice", {
    email: "alice@example.com",
    email_verified: true,
  }).firestore(DATABASE_ID);

  await assertFails(
    setDoc(doc(aliceDb, "users", "alice"), {
      ...validFreeUserPayload("alice"),
      premiumActive: true,
      premiumTier: "pro",
      premiumSource: "play_billing",
    })
  );

  await assertSucceeds(setDoc(doc(aliceDb, "users", "alice"), validFreeUserPayload("alice")));

  await assertFails(
    updateDoc(doc(aliceDb, "users", "alice"), {
      premiumActive: true,
      updatedAt: serverTimestamp(),
    })
  );
  await assertFails(
    updateDoc(doc(aliceDb, "users", "alice"), {
      premiumTier: "lifetime",
      updatedAt: serverTimestamp(),
    })
  );
});

test("owner can update allowed profile fields without altering createdAt or premium fields", async () => {
  const aliceDb = testEnv.authenticatedContext("alice", {
    email: "alice@example.com",
    email_verified: true,
  }).firestore(DATABASE_ID);

  await assertSucceeds(setDoc(doc(aliceDb, "users", "alice"), validFreeUserPayload("alice", "google.com")));

  await assertSucceeds(
    updateDoc(doc(aliceDb, "users", "alice"), {
      displayName: "Alice Updated",
      providerId: "facebook.com",
      updatedAt: serverTimestamp(),
    })
  );

  await assertFails(
    updateDoc(doc(aliceDb, "users", "alice"), {
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    })
  );
});

test("cross-user access, delete, and shadow ghost fields are denied", async () => {
  const aliceDb = testEnv.authenticatedContext("alice").firestore(DATABASE_ID);
  const bobDb = testEnv.authenticatedContext("bob").firestore(DATABASE_ID);

  await assertSucceeds(setDoc(doc(aliceDb, "users", "alice"), validFreeUserPayload("alice")));

  await assertFails(getDoc(doc(bobDb, "users", "alice")));
  await assertFails(
    updateDoc(doc(bobDb, "users", "alice"), {
      displayName: "Hacked",
      updatedAt: serverTimestamp(),
    })
  );

  await assertFails(deleteDoc(doc(aliceDb, "users", "alice")));
  await assertFails(
    setDoc(doc(aliceDb, "users", "alice2"), {
      ...validFreeUserPayload("alice2"),
      role: "admin",
    })
  );
});

test("verified admin can grant premium entitlement on existing user", async () => {
  const aliceDb = testEnv.authenticatedContext("alice").firestore(DATABASE_ID);
  await assertSucceeds(setDoc(doc(aliceDb, "users", "alice"), validFreeUserPayload("alice")));

  const adminDb = testEnv.authenticatedContext("admin-uid", {
    email: "hdb4249@gmail.com",
    email_verified: true,
  }).firestore(DATABASE_ID);

  await assertSucceeds(
    updateDoc(doc(adminDb, "users", "alice"), {
      premiumActive: true,
      premiumTier: "pro",
      premiumSource: "admin_grant",
      updatedAt: serverTimestamp(),
    })
  );
});
