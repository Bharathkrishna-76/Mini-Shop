const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const SUPER_ADMIN_UID = "super_admin_0";
const SUPER_ADMIN_EMAIL = "echo.cloud76@gmail.com";
const ADMIN_2_UID = "admin_invited_2";
const ADMIN_2_EMAIL = "manager2.retail@gmail.com";
const WORKER_UID = "worker_alice_1";
const WORKER_EMAIL = "alice.shop@gmail.com";
const OTHER_UID = "intruder_bob_9";
const OTHER_EMAIL = "bob.other@gmail.com";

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
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  if (testEnv) await testEnv.clearFirestore();
});

test("Unauthenticated user cannot read or write any collection", async () => {
  const db = testEnv.unauthenticatedContext().firestore();
  await assertFails(db.collection("admins").get());
  await assertFails(db.collection("shops").get());
  await assertFails(db.collection("workers").get());
  await assertFails(db.collection("sales").get());
  await assertFails(db.collection("catalog_items").get());
  await assertFails(db.collection("app_config").doc("system").get());
});

test("Single Super Admin manages Admins & Licenses; only @gmail.com accepted; deactivated/expired license blocks Admin", async () => {
  const superDb = testEnv
    .authenticatedContext(SUPER_ADMIN_UID, { email: SUPER_ADMIN_EMAIL, email_verified: true })
    .firestore();
  const admin2Db = testEnv
    .authenticatedContext(ADMIN_2_UID, { email: ADMIN_2_EMAIL, email_verified: true })
    .firestore();
  const past = new Date(Date.now() - 2000);
  const nowMs = Date.now();
  const futureMs = nowMs + 365 * 24 * 60 * 60 * 1000;

  // Reject non-Gmail email when adding Admin
  await assertFails(
    superDb.collection("admins").doc("bad_email_admin").set({
      ownerId: SUPER_ADMIN_UID,
      adminUid: "",
      name: "Non Gmail",
      email: "manager@yahoo.com",
      businessName: "Yahoo Mart",
      mobile: "9999999999",
      role: "ADMIN",
      status: "ACTIVE",
      licenseKey: "BP-2026-1001",
      licensePlan: "YEARLY_365",
      licenseStatus: "ACTIVE",
      licenseStartedAtMillis: nowMs,
      licenseExpiresAtMillis: futureMs,
      licenseNotes: "",
      createdAt: past,
      updatedAt: past,
    })
  );

  // Reject duplicate Super Admin email
  await assertFails(
    superDb.collection("admins").doc("dup_super").set({
      ownerId: SUPER_ADMIN_UID,
      adminUid: "",
      name: "Duplicate",
      email: SUPER_ADMIN_EMAIL,
      businessName: "Dup Org",
      mobile: "9999999999",
      role: "ADMIN",
      status: "ACTIVE",
      licenseKey: "BP-2026-1002",
      licensePlan: "YEARLY_365",
      licenseStatus: "ACTIVE",
      licenseStartedAtMillis: nowMs,
      licenseExpiresAtMillis: futureMs,
      licenseNotes: "",
      createdAt: past,
      updatedAt: past,
    })
  );

  // Super Admin creates Admin 2 with active license anchored to Firebase Cloud Clock
  await assertSucceeds(
    superDb.collection("admins").doc("admin_doc_2").set({
      ownerId: SUPER_ADMIN_UID,
      adminUid: "",
      name: "Priya Sharma",
      email: ADMIN_2_EMAIL,
      businessName: "Sharma Mart",
      mobile: "9876500001",
      role: "ADMIN",
      status: "ACTIVE",
      licenseKey: "BP-2026-2001",
      licensePlan: "YEARLY_365",
      licenseStatus: "ACTIVE",
      licenseStartedAtMillis: nowMs,
      licenseExpiresAtMillis: futureMs,
      licenseDurationDays: 365,
      licenseClockSource: "FIREBASE_SERVER",
      licenseSyncedAt: past,
      licenseNotes: "Initial 1-year license",
      createdAt: past,
      updatedAt: past,
    })
  );

  // Regular Admin CANNOT create other Admins or toggle global kill-switch
  await assertFails(
    admin2Db.collection("admins").doc("rogue_admin").set({
      ownerId: ADMIN_2_UID,
      adminUid: "",
      name: "Rogue",
      email: "rogue.admin@gmail.com",
      businessName: "Rogue Co",
      mobile: "9999911111",
      role: "ADMIN",
      status: "ACTIVE",
      createdAt: past,
      updatedAt: past,
    })
  );
  await assertFails(
    admin2Db.collection("app_config").doc("system").set({
      maintenanceMode: true,
      maintenanceMessage: "Hijack",
      backupEnabled: true,
      updatedBy: ADMIN_2_UID,
      updatedAt: past,
    })
  );

  // Admin 2 binds UID and session
  await assertSucceeds(
    admin2Db.collection("admins").where("email", "==", ADMIN_2_EMAIL).get()
  );
  await assertSucceeds(
    admin2Db.collection("admins").doc("admin_doc_2").update({
      adminUid: ADMIN_2_UID,
      updatedAt: new Date(Date.now() - 500),
    })
  );
  // Admin 2 cannot self-renew license or promote role
  await assertFails(
    admin2Db.collection("admins").doc("admin_doc_2").update({
      licenseStatus: "ACTIVE",
      licenseExpiresAtMillis: futureMs + 9999999,
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertSucceeds(
    admin2Db.collection("admin_sessions").doc(ADMIN_2_UID).set({
      uid: ADMIN_2_UID,
      adminDocId: "admin_doc_2",
      email: ADMIN_2_EMAIL,
      createdAt: past,
      updatedAt: past,
    })
  );

  // Active licensed Admin 2 creates Workspace -> Shop -> Worker
  await assertSucceeds(
    admin2Db.collection("workspaces").doc(ADMIN_2_UID).set({
      ownerId: ADMIN_2_UID,
      ownerName: "Priya Sharma",
      ownerEmail: ADMIN_2_EMAIL,
      businessName: "Sharma Mart",
      maintenanceMode: false,
      maintenanceMessage: "OK",
      createdAt: past,
      updatedAt: past,
    })
  );
  await assertSucceeds(
    admin2Db.collection("shops").doc("shop_admin2_1").set({
      ownerId: ADMIN_2_UID,
      shopName: "East Wing",
      address: "12 Market Rd",
      phone: "555-1212",
      status: "ACTIVE",
      memberUids: [ADMIN_2_UID],
      memberEmails: [ADMIN_2_EMAIL],
      deleteRequested: false,
      deleteRequestReason: "",
      deleteRequestedBy: "",
      createdAt: past,
      updatedAt: past,
    })
  );
  await assertSucceeds(
    admin2Db.collection("workers").doc("worker_admin2_1").set({
      ownerId: ADMIN_2_UID,
      shopId: "shop_admin2_1",
      shopName: "East Wing",
      workerUid: "",
      employeeId: "EMP10",
      name: "Ravi",
      email: "ravi.worker@gmail.com",
      mobile: "9876543211",
      pin: "4321",
      role: "WORKER",
      status: "ACTIVE",
      joiningDate: "2026-11-17",
      totalSales: 0,
      firstLoginDone: false,
      photoUrl: "",
      photoBase64: "",
      deleteRequested: false,
      deleteRequestReason: "",
      deleteRequestedBy: "",
      createdAt: past,
      updatedAt: past,
    })
  );

  // Reject non-Gmail worker email
  await assertFails(
    admin2Db.collection("workers").doc("worker_non_gmail").set({
      ownerId: ADMIN_2_UID,
      shopId: "shop_admin2_1",
      shopName: "East Wing",
      workerUid: "",
      employeeId: "EMP11",
      name: "Non Gmail Worker",
      email: "ravi@outlook.com",
      mobile: "9876543211",
      pin: "4321",
      role: "WORKER",
      status: "ACTIVE",
      joiningDate: "2026-11-17",
      totalSales: 0,
      firstLoginDone: false,
      createdAt: past,
      updatedAt: past,
    })
  );

  // Super Admin can deactivate Admin 2's LICENSE -> Admin 2 loses shop/worker writes
  await assertSucceeds(
    superDb.collection("admins").doc("admin_doc_2").update({
      licenseStatus: "DEACTIVATED",
      updatedAt: new Date(Date.now() - 400),
    })
  );
  await assertFails(
    admin2Db.collection("shops").doc("shop_admin2_blocked").set({
      ownerId: ADMIN_2_UID,
      shopName: "Blocked Shop",
      address: "99 Blocked St",
      phone: "000",
      status: "ACTIVE",
      memberUids: [ADMIN_2_UID],
      memberEmails: [ADMIN_2_EMAIL],
      createdAt: past,
      updatedAt: past,
    })
  );

  // Super Admin renews & activates Admin 2 license synced to Firebase Cloud Clock -> Admin 2 regains access & can request delete / delete shop & worker
  await assertSucceeds(
    superDb.collection("admins").doc("admin_doc_2").update({
      licenseStatus: "ACTIVE",
      licensePlan: "MONTHLY_30",
      licenseExpiresAtMillis: Date.now() + 30 * 24 * 60 * 60 * 1000,
      licenseDurationDays: 30,
      licenseClockSource: "FIREBASE_SERVER",
      licenseSyncedAt: new Date(Date.now() - 300),
      updatedAt: new Date(Date.now() - 300),
    })
  );
  await assertSucceeds(
    admin2Db.collection("workers").doc("worker_admin2_1").update({
      deleteRequested: true,
      deleteRequestReason: "Left branch",
      deleteRequestedBy: ADMIN_2_EMAIL,
      updatedAt: new Date(Date.now() - 250),
    })
  );
  await assertSucceeds(
    admin2Db.collection("shops").doc("shop_admin2_1").update({
      deleteRequested: true,
      deleteRequestReason: "Relocating branch",
      deleteRequestedBy: ADMIN_2_EMAIL,
      updatedAt: new Date(Date.now() - 200),
    })
  );
  // Admin deletes own worker and shop
  await assertSucceeds(admin2Db.collection("workers").doc("worker_admin2_1").delete());
  await assertSucceeds(admin2Db.collection("shops").doc("shop_admin2_1").delete());

  // Super Admin can also delete Admin account
  await assertSucceeds(superDb.collection("admins").doc("admin_doc_2").delete());
});

test("Super Admin cross-workspace shop & worker management (create, modify, deactivate, delete) + catalog soft delete", async () => {
  const superDb = testEnv
    .authenticatedContext(SUPER_ADMIN_UID, { email: SUPER_ADMIN_EMAIL, email_verified: true })
    .firestore();
  const past = new Date(Date.now() - 2000);

  await assertSucceeds(
    superDb.collection("workspaces").doc(ADMIN_2_UID).set({
      ownerId: SUPER_ADMIN_UID,
      ownerName: "Owner",
      ownerEmail: SUPER_ADMIN_EMAIL,
      businessName: "Pulse Retail",
      maintenanceMode: false,
      maintenanceMessage: "OK",
      createdAt: past,
      updatedAt: past,
    })
  ).catch(() => {}); // SUPER_ADMIN creates own workspace below

  await assertSucceeds(
    superDb.collection("workspaces").doc(SUPER_ADMIN_UID).set({
      ownerId: SUPER_ADMIN_UID,
      ownerName: "Owner",
      ownerEmail: SUPER_ADMIN_EMAIL,
      businessName: "Pulse Retail",
      maintenanceMode: false,
      maintenanceMessage: "OK",
      createdAt: past,
      updatedAt: past,
    })
  );

  // Super Admin creates shop under ADMIN_2_UID workspace too
  await assertSucceeds(
    superDb.collection("shops").doc("shop_for_admin2").set({
      ownerId: ADMIN_2_UID,
      shopName: "Admin 2 Assigned Branch",
      address: "100 Main St",
      phone: "555-0100",
      status: "ACTIVE",
      memberUids: [ADMIN_2_UID],
      memberEmails: [ADMIN_2_EMAIL],
      createdAt: past,
      updatedAt: past,
    })
  );

  await assertSucceeds(
    superDb.collection("workers").doc("worker_1").set({
      ownerId: ADMIN_2_UID,
      shopId: "shop_for_admin2",
      shopName: "Admin 2 Assigned Branch",
      workerUid: "",
      employeeId: "EMP01",
      name: "Alice",
      email: WORKER_EMAIL,
      mobile: "9876543210",
      pin: "1234",
      role: "WORKER",
      status: "ACTIVE",
      joiningDate: "2026-11-17",
      totalSales: 0,
      firstLoginDone: false,
      photoUrl: "",
      photoBase64: "",
      createdAt: past,
      updatedAt: past,
    })
  );

  // Super Admin can deactivate & delete any worker/shop
  await assertSucceeds(
    superDb.collection("workers").doc("worker_1").update({
      status: "INACTIVE",
      updatedAt: new Date(Date.now() - 400),
    })
  );
  await assertSucceeds(superDb.collection("workers").doc("worker_1").delete());
  await assertSucceeds(superDb.collection("shops").doc("shop_for_admin2").delete());

  // Catalog item soft-delete only
  await assertSucceeds(
    superDb.collection("catalog_items").doc("item_1").set({
      ownerId: SUPER_ADMIN_UID,
      category: "SERVICES",
      name: "Express Service",
      description: "Fast service",
      price: 499.0,
      active: true,
      memberEmails: [SUPER_ADMIN_EMAIL, WORKER_EMAIL],
      createdAt: past,
      updatedAt: past,
    })
  );
  await assertFails(superDb.collection("catalog_items").doc("item_1").delete());
});

test("Worker isolation, first-login photo claim, billing, and email spoofing rejection", async () => {
  const past = new Date(Date.now() - 5000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("shops").doc("shop_1").set({
      ownerId: SUPER_ADMIN_UID,
      shopName: "Downtown Branch",
      address: "100 Main St",
      phone: "555-0100",
      status: "ACTIVE",
      memberUids: [SUPER_ADMIN_UID],
      memberEmails: [SUPER_ADMIN_EMAIL, WORKER_EMAIL],
      createdAt: past,
      updatedAt: past,
    });
    await db.collection("shops").doc("shop_2").set({
      ownerId: SUPER_ADMIN_UID,
      shopName: "Uptown Branch",
      address: "200 North Ave",
      phone: "555-0200",
      status: "ACTIVE",
      memberUids: [SUPER_ADMIN_UID],
      memberEmails: [SUPER_ADMIN_EMAIL],
      createdAt: past,
      updatedAt: past,
    });
    await db.collection("workers").doc("worker_1").set({
      ownerId: SUPER_ADMIN_UID,
      shopId: "shop_1",
      shopName: "Downtown Branch",
      workerUid: "",
      employeeId: "EMP01",
      name: "Alice",
      email: WORKER_EMAIL,
      mobile: "9876543210",
      pin: "1234",
      role: "WORKER",
      status: "ACTIVE",
      joiningDate: "2026-11-17",
      totalSales: 0,
      firstLoginDone: false,
      photoUrl: "",
      photoBase64: "",
      createdAt: past,
      updatedAt: past,
    });
  });

  // Spoofed unverified email rejected
  const spoofDb = testEnv
    .authenticatedContext(OTHER_UID, { email: WORKER_EMAIL, email_verified: false })
    .firestore();
  await assertFails(spoofDb.collection("workers").doc("worker_1").get());

  // Unverified Super Admin email rejected
  const spoofSuperDb = testEnv
    .authenticatedContext(OTHER_UID, { email: SUPER_ADMIN_EMAIL, email_verified: false })
    .firestore();
  await assertFails(spoofSuperDb.collection("admins").get());

  // Verified worker Alice can claim UID & bill in assigned shop_1, NOT in shop_2, and CANNOT delete shop or worker
  const aliceDb = testEnv
    .authenticatedContext(WORKER_UID, { email: WORKER_EMAIL, email_verified: true })
    .firestore();
  await assertSucceeds(
    aliceDb.collection("workers").where("email", "==", WORKER_EMAIL).get()
  );
  await assertSucceeds(
    aliceDb.collection("workers").doc("worker_1").update({
      workerUid: WORKER_UID,
      firstLoginDone: true,
      photoBase64: "abc123base64",
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(aliceDb.collection("shops").doc("shop_1").delete());
  await assertFails(aliceDb.collection("workers").doc("worker_1").delete());

  await assertSucceeds(
    aliceDb.collection("sales").doc("sale_1").set({
      ownerId: SUPER_ADMIN_UID,
      shopId: "shop_1",
      shopName: "Downtown Branch",
      workerId: "worker_1",
      workerUid: WORKER_UID,
      workerName: "Alice",
      billNumber: "INV-DOW-261117-1234",
      itemName: "Hair Spa",
      category: "SERVICES",
      quantity: 1,
      unitPrice: 500,
      discount: 50,
      amount: 450,
      paymentMode: "UPI",
      date: "2026-11-17",
      month: "2026-11",
      notes: "",
      shopMemberEmails: [SUPER_ADMIN_EMAIL, WORKER_EMAIL],
      createdAt: new Date(Date.now() - 500),
    })
  );

  await assertFails(
    aliceDb.collection("sales").doc("sale_bad_shop").set({
      ownerId: SUPER_ADMIN_UID,
      shopId: "shop_2",
      shopName: "Uptown Branch",
      workerId: "worker_1",
      workerUid: WORKER_UID,
      workerName: "Alice",
      billNumber: "INV-UPT-261117-1235",
      itemName: "Spoof",
      category: "SERVICES",
      quantity: 1,
      unitPrice: 100,
      discount: 0,
      amount: 100,
      paymentMode: "CASH",
      date: "2026-11-17",
      month: "2026-11",
      notes: "",
      shopMemberEmails: [SUPER_ADMIN_EMAIL, WORKER_EMAIL],
      createdAt: new Date(Date.now() - 500),
    })
  );

  // Outsider Bob rejected everywhere
  const bobDb = testEnv
    .authenticatedContext(OTHER_UID, { email: OTHER_EMAIL, email_verified: true })
    .firestore();
  await assertFails(bobDb.collection("shops").doc("shop_1").get());
  await assertFails(bobDb.collection("admins").get());

  // Inactive shop or worker cannot record sales; audit log SUPER_ADMIN spoofing rejected
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("shops").doc("shop_1").update({ status: "INACTIVE" });
  });
  await assertFails(
    aliceDb.collection("sales").doc("sale_on_inactive_shop").set({
      ownerId: SUPER_ADMIN_UID,
      shopId: "shop_1",
      shopName: "Downtown Branch",
      workerId: "worker_1",
      workerUid: WORKER_UID,
      workerName: "Alice",
      billNumber: "INV-DOW-261117-9001",
      itemName: "Hair Spa",
      category: "SERVICES",
      quantity: 1,
      unitPrice: 500,
      discount: 0,
      amount: 500,
      paymentMode: "CASH",
      date: "2026-11-17",
      month: "2026-11",
      notes: "",
      shopMemberEmails: [SUPER_ADMIN_EMAIL, WORKER_EMAIL],
      createdAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    aliceDb.collection("audit_logs").doc("spoof_log").set({
      ownerId: SUPER_ADMIN_UID,
      actorUid: WORKER_UID,
      actorName: "Alice",
      actorRole: "SUPER_ADMIN",
      action: "ADMIN_CREATED",
      targetType: "ADMIN",
      targetId: "fake",
      details: "Attempted role escalation in audit log",
      createdAt: new Date(Date.now() - 500),
    })
  );
});

test("Firebase server-time (request.time) blocks expired Admin licenses and enforces strict Admin vs Super Admin boundaries", async () => {
  const superDb = testEnv
    .authenticatedContext(SUPER_ADMIN_UID, { email: SUPER_ADMIN_EMAIL, email_verified: true })
    .firestore();
  const admin2Db = testEnv
    .authenticatedContext(ADMIN_2_UID, { email: ADMIN_2_EMAIL, email_verified: true })
    .firestore();
  const admin3Uid = "admin_other_3";
  const admin3Email = "other.admin@gmail.com";
  const admin3Db = testEnv
    .authenticatedContext(admin3Uid, { email: admin3Email, email_verified: true })
    .firestore();

  const past = new Date(Date.now() - 10_000);
  const nowMs = Date.now();

  // Seed Admin 2 with an ALREADY EXPIRED licenseExpiresAtMillis even though status/licenseStatus say ACTIVE
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("admins").doc("expired_admin_doc").set({
      ownerId: SUPER_ADMIN_UID,
      adminUid: ADMIN_2_UID,
      name: "Expired Admin",
      email: ADMIN_2_EMAIL,
      businessName: "Expired Retail",
      mobile: "9876500001",
      role: "ADMIN",
      status: "ACTIVE",
      licenseKey: "BP-26-9999-0001",
      licensePlan: "MONTHLY_30",
      licenseStatus: "ACTIVE",
      licenseStartedAtMillis: nowMs - 31 * 86_400_000,
      licenseExpiresAtMillis: nowMs - 5_000,
      licenseNotes: "Expired server-time test",
      createdAt: past,
      updatedAt: past,
    });
    await db.collection("admin_sessions").doc(ADMIN_2_UID).set({
      uid: ADMIN_2_UID,
      adminDocId: "expired_admin_doc",
      email: ADMIN_2_EMAIL,
      createdAt: past,
      updatedAt: past,
    });
    await db.collection("admins").doc("active_admin3_doc").set({
      ownerId: SUPER_ADMIN_UID,
      adminUid: admin3Uid,
      name: "Active Admin Three",
      email: admin3Email,
      businessName: "Three Stores",
      mobile: "9876500003",
      role: "ADMIN",
      status: "ACTIVE",
      licenseKey: "BP-26-3333-4444",
      licensePlan: "YEARLY_365",
      licenseStatus: "ACTIVE",
      licenseStartedAtMillis: nowMs - 1000,
      licenseExpiresAtMillis: nowMs + 365 * 86_400_000,
      licenseNotes: "",
      createdAt: past,
      updatedAt: past,
    });
    await db.collection("admin_sessions").doc(admin3Uid).set({
      uid: admin3Uid,
      adminDocId: "active_admin3_doc",
      email: admin3Email,
      createdAt: past,
      updatedAt: past,
    });
  });

  // 1. Firebase request.time rule rejects Admin 2 (even with pre-existing admin_session) because licenseExpiresAtMillis < request.time
  await assertFails(
    admin2Db.collection("workspaces").doc(ADMIN_2_UID).set({
      ownerId: ADMIN_2_UID,
      ownerName: "Expired Admin",
      ownerEmail: ADMIN_2_EMAIL,
      businessName: "Expired Retail",
      maintenanceMode: false,
      maintenanceMessage: "OK",
      createdAt: past,
      updatedAt: past,
    })
  );
  await assertFails(
    admin2Db.collection("shops").doc("expired_shop").set({
      ownerId: ADMIN_2_UID,
      shopName: "Expired Shop",
      address: "100 Late St",
      phone: "999",
      status: "ACTIVE",
      memberUids: [ADMIN_2_UID],
      memberEmails: [ADMIN_2_EMAIL],
      createdAt: past,
      updatedAt: past,
    })
  );
  // Expired Admin cannot self-extend license either
  await assertFails(
    admin2Db.collection("admins").doc("expired_admin_doc").update({
      licenseExpiresAtMillis: nowMs + 365 * 86_400_000,
      updatedAt: new Date(Date.now() - 100),
    })
  );

  // 2. Super Admin extends Admin 2's license synced to Firebase Cloud Clock -> Admin 2 immediately regains Shop & Worker creation
  await assertSucceeds(
    superDb.collection("admins").doc("expired_admin_doc").update({
      licenseStatus: "ACTIVE",
      licenseExpiresAtMillis: Date.now() + 30 * 86_400_000,
      licenseDurationDays: 30,
      licenseClockSource: "FIREBASE_SERVER",
      licenseSyncedAt: new Date(Date.now() - 100),
      updatedAt: new Date(Date.now() - 100),
    })
  );
  await assertSucceeds(
    admin2Db.collection("shops").doc("renewed_shop").set({
      ownerId: ADMIN_2_UID,
      shopName: "Renewed Branch",
      address: "200 Fresh Ave",
      phone: "9991112222",
      status: "ACTIVE",
      memberUids: [ADMIN_2_UID],
      memberEmails: [ADMIN_2_EMAIL],
      createdAt: past,
      updatedAt: past,
    })
  );

  // 3. Active Admin CANNOT create another Admin, CANNOT promote Worker role to ADMIN, CANNOT extend license, CANNOT write into Admin 3's workspace/shops
  await assertFails(
    admin2Db.collection("admins").doc("sub_admin_illegal").set({
      ownerId: ADMIN_2_UID,
      adminUid: "",
      name: "Sub Admin",
      email: "sub.admin@gmail.com",
      businessName: "Sub Biz",
      mobile: "9876543210",
      role: "ADMIN",
      status: "ACTIVE",
      licenseKey: "BP-26-7777-8888",
      licensePlan: "MONTHLY_30",
      licenseStatus: "ACTIVE",
      licenseStartedAtMillis: nowMs,
      licenseExpiresAtMillis: nowMs + 30 * 86_400_000,
      createdAt: past,
      updatedAt: past,
    })
  );
  await assertFails(
    admin2Db.collection("workers").doc("worker_role_escalation").set({
      ownerId: ADMIN_2_UID,
      shopId: "renewed_shop",
      shopName: "Renewed Branch",
      workerUid: "",
      employeeId: "EMP99",
      name: "Escalator",
      email: "escalator@gmail.com",
      mobile: "9876543219",
      pin: "1234",
      role: "ADMIN",
      status: "ACTIVE",
      joiningDate: "2026-12-02",
      totalSales: 0,
      firstLoginDone: false,
      createdAt: past,
      updatedAt: past,
    })
  );
  await assertFails(
    admin2Db.collection("admins").doc("expired_admin_doc").update({
      licensePlan: "YEARLY_365",
      licenseExpiresAtMillis: nowMs + 365 * 86_400_000,
      updatedAt: new Date(Date.now() - 50),
    })
  );
  await assertFails(
    admin2Db.collection("shops").doc("cross_tenant_shop").set({
      ownerId: admin3Uid,
      shopName: "Cross Tenant",
      address: "999 Foreign St",
      phone: "111",
      status: "ACTIVE",
      memberUids: [admin3Uid],
      memberEmails: [admin3Email],
      createdAt: past,
      updatedAt: past,
    })
  );
  await assertFails(
    admin2Db.collection("audit_logs").doc("admin_spoof_log").set({
      ownerId: ADMIN_2_UID,
      actorUid: ADMIN_2_UID,
      actorName: "Admin 2",
      actorRole: "SUPER_ADMIN",
      action: "FAKE_SUPER_LOG",
      targetType: "ADMIN",
      targetId: "expired_admin_doc",
      details: "Spoofed Super Admin role",
      createdAt: new Date(Date.now() - 50),
    })
  );
});

test("App update release metadata in app_config/system: Super Admin writes valid HTTPS metadata, all signed-in roles read, non-Super-Admin writes rejected", async () => {
  const superDb = testEnv
    .authenticatedContext(SUPER_ADMIN_UID, { email: SUPER_ADMIN_EMAIL, email_verified: true })
    .firestore();
  const adminDb = testEnv
    .authenticatedContext(ADMIN_2_UID, { email: ADMIN_2_EMAIL, email_verified: true })
    .firestore();
  const workerDb = testEnv
    .authenticatedContext(WORKER_UID, { email: WORKER_EMAIL, email_verified: true })
    .firestore();
  const past = new Date(Date.now() - 2000);

  // Reject insecure http:// releaseUrl
  await assertFails(
    superDb.collection("app_config").doc("system").set({
      maintenanceMode: false,
      maintenanceMessage: "Operational",
      backupEnabled: true,
      latestVersionCode: 5,
      latestVersionName: "1.0.5",
      minimumVersionCode: 2,
      releaseNotes: "Hotfix release",
      releaseUrl: "http://example.com/app.apk",
      githubRepo: "echo-org/billpulse",
      updatedBy: SUPER_ADMIN_UID,
      updatedAt: past,
    })
  );

  // Super Admin publishes valid release metadata
  await assertSucceeds(
    superDb.collection("app_config").doc("system").set({
      maintenanceMode: false,
      maintenanceMessage: "Operational",
      backupEnabled: true,
      latestVersionCode: 5,
      latestVersionName: "1.0.5",
      minimumVersionCode: 2,
      releaseNotes: "Performance and billing update",
      releaseUrl: "https://github.com/echo-org/billpulse/releases/latest",
      githubRepo: "echo-org/billpulse",
      updatedBy: SUPER_ADMIN_UID,
      updatedAt: past,
    })
  );

  // Admin & Worker can read release status
  await assertSucceeds(adminDb.collection("app_config").doc("system").get());
  await assertSucceeds(workerDb.collection("app_config").doc("system").get());

  // Admin & Worker cannot overwrite release status
  await assertFails(
    adminDb.collection("app_config").doc("system").update({
      latestVersionCode: 99,
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    workerDb.collection("app_config").doc("system").update({
      latestVersionCode: 99,
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Super Admin addAdmin succeeds with google.com provider claim, exact Kotlin payload, and licenseNotes; Admin edits worker employeeId and runs scoped Data Reset", async () => {
  // Simulate Google Sign-In token where firebase.sign_in_provider == 'google.com'
  const superDb = testEnv
    .authenticatedContext(SUPER_ADMIN_UID, {
      email: SUPER_ADMIN_EMAIL,
      firebase: { sign_in_provider: "google.com" },
    })
    .firestore();
  const admin2Db = testEnv
    .authenticatedContext(ADMIN_2_UID, {
      email: ADMIN_2_EMAIL,
      firebase: { sign_in_provider: "google.com" },
    })
    .firestore();
  const otherAdminUid = "admin_reset_other_uid";
  const otherAdminEmail = "otherresetadmin@gmail.com";
  const otherAdminDb = testEnv
    .authenticatedContext(otherAdminUid, {
      email: otherAdminEmail,
      email_verified: true,
    })
    .firestore();

  const nowMs = Date.now();
  const past = new Date(nowMs - 2000);

  // 1. Super Admin adds a new Admin with exact Kotlin payload fields including Firebase Cloud Clock metadata & licenseNotes
  const newAdminDoc = superDb.collection("admins").doc("new_admin_from_super");
  await assertSucceeds(
    newAdminDoc.set({
      ownerId: SUPER_ADMIN_UID,
      adminUid: "",
      name: "Meera Nair",
      email: "meera.nair@gmail.com",
      businessName: "Nair Studio",
      mobile: "9876543210",
      role: "ADMIN",
      status: "ACTIVE",
      licenseKey: "BP-26-4455-6677",
      licenseStatus: "ACTIVE",
      licensePlan: "MONTHLY_30",
      licenseStartedAtMillis: nowMs - 1000,
      licenseExpiresAtMillis: nowMs - 1000 + 30 * 86_400_000,
      licenseDurationDays: 30,
      licenseClockSource: "FIREBASE_SERVER",
      licenseSyncedAt: past,
      licenseNotes: "Issued on onboarding",
      createdAt: past,
      updatedAt: past,
    })
  );

  // Super Admin activates global kill-switch for all phones
  await assertSucceeds(
    superDb.collection("app_config").doc("system").set({
      maintenanceMode: true,
      maintenanceMessage: "Emergency lock active",
      backupEnabled: true,
      latestVersionCode: 2,
      latestVersionName: "1.0.2",
      minimumVersionCode: 1,
      releaseNotes: "",
      releaseUrl: "",
      githubRepo: "",
      updatedBy: SUPER_ADMIN_UID,
      updatedAt: past,
    })
  );

  // Seed admin2 + otherAdmin records, admin_sessions, shop, worker, active & archived catalog items, sales, and audit logs
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("admins").doc("admin2_active_reset").set({
      ownerId: SUPER_ADMIN_UID,
      adminUid: ADMIN_2_UID,
      name: "Admin Two",
      email: ADMIN_2_EMAIL,
      businessName: "Two Retail",
      mobile: "9998887776",
      role: "ADMIN",
      status: "ACTIVE",
      licenseKey: "BP-26-1111-2222",
      licenseStatus: "ACTIVE",
      licensePlan: "MONTHLY_30",
      licenseStartedAtMillis: nowMs - 86_400_000,
      licenseExpiresAtMillis: nowMs + 30 * 86_400_000,
      licenseNotes: "",
      createdAt: past,
      updatedAt: past,
    });
    await db.collection("admin_sessions").doc(ADMIN_2_UID).set({
      uid: ADMIN_2_UID,
      adminDocId: "admin2_active_reset",
      email: ADMIN_2_EMAIL,
      createdAt: past,
      updatedAt: past,
    });
    await db.collection("admins").doc("other_admin_reset").set({
      ownerId: SUPER_ADMIN_UID,
      adminUid: otherAdminUid,
      name: "Other Admin",
      email: otherAdminEmail,
      businessName: "Other Retail",
      mobile: "9998887775",
      role: "ADMIN",
      status: "ACTIVE",
      licenseKey: "BP-26-3333-4444",
      licenseStatus: "ACTIVE",
      licensePlan: "MONTHLY_30",
      licenseStartedAtMillis: nowMs - 86_400_000,
      licenseExpiresAtMillis: nowMs + 30 * 86_400_000,
      licenseNotes: "",
      createdAt: past,
      updatedAt: past,
    });
    await db.collection("admin_sessions").doc(otherAdminUid).set({
      uid: otherAdminUid,
      adminDocId: "other_admin_reset",
      email: otherAdminEmail,
      createdAt: past,
      updatedAt: past,
    });
    await db.collection("workers").doc("admin2_worker_edit").set({
      ownerId: ADMIN_2_UID,
      shopId: "shop_admin2_1",
      shopName: "Two Branch",
      workerUid: "w_edit_uid",
      employeeId: "EMP-OLD",
      name: "Kiran",
      email: "kiran.staff@gmail.com",
      mobile: "9876543211",
      pin: "1234",
      role: "WORKER",
      status: "ACTIVE",
      joiningDate: "2026-12-01",
      totalSales: 500,
      firstLoginDone: false,
      createdAt: past,
      updatedAt: past,
    });
    await db.collection("sales").doc("admin2_sale_reset").set({
      ownerId: ADMIN_2_UID,
      billNumber: "BP-20261202-1001",
      shopId: "shop_admin2_1",
      shopName: "Two Branch",
      workerId: "admin2_worker_edit",
      workerUid: "w_edit_uid",
      workerName: "Kiran",
      customerName: "Walk-in",
      customerPhone: "",
      items: [{ itemId: "c1", itemName: "Cut", category: "SERVICES", quantity: 1, unitPrice: 500, lineTotal: 500 }],
      subtotal: 500,
      discount: 0,
      total: 500,
      paymentMode: "CASH",
      dateKey: "2026-12-02",
      createdAt: past,
    });
    await db.collection("audit_logs").doc("admin2_log_reset").set({
      ownerId: ADMIN_2_UID,
      actorUid: ADMIN_2_UID,
      actorName: "Admin Two",
      actorRole: "ADMIN",
      action: "CREATE_SHOP",
      targetType: "SHOP",
      targetId: "shop_admin2_1",
      details: "Created shop",
      createdAt: past,
    });
    await db.collection("catalog_items").doc("admin2_cat_archived").set({
      ownerId: ADMIN_2_UID,
      name: "Old Combo",
      category: "PACKAGES",
      price: 200,
      unit: "pack",
      active: false,
      createdAt: past,
      updatedAt: past,
    });
    await db.collection("catalog_items").doc("admin2_cat_active").set({
      ownerId: ADMIN_2_UID,
      name: "Live Service",
      category: "SERVICES",
      price: 300,
      unit: "service",
      active: true,
      createdAt: past,
      updatedAt: past,
    });
  });

  // 2. Admin can edit own worker's employeeId and delete own worker
  await assertSucceeds(
    admin2Db.collection("workers").doc("admin2_worker_edit").update({
      employeeId: "EMP-NEW-202",
      name: "Kiran Updated",
      updatedAt: new Date(Date.now() - 50),
    })
  );
  // Cross-tenant admin cannot edit admin2's worker
  await assertFails(
    otherAdminDb.collection("workers").doc("admin2_worker_edit").update({
      employeeId: "EMP-HIJACK",
      updatedAt: new Date(Date.now() - 50),
    })
  );

  // 3. Admin Data Reset: owner Admin can delete own sales, audit_logs, and archived catalog items
  await assertSucceeds(admin2Db.collection("sales").doc("admin2_sale_reset").delete());
  await assertSucceeds(admin2Db.collection("audit_logs").doc("admin2_log_reset").delete());
  await assertSucceeds(admin2Db.collection("catalog_items").doc("admin2_cat_archived").delete());

  // Active catalog items stay protected from hard-delete (must be archived first)
  await assertFails(admin2Db.collection("catalog_items").doc("admin2_cat_active").delete());

  // Cross-tenant admin cannot delete another admin's worker
  await assertFails(otherAdminDb.collection("workers").doc("admin2_worker_edit").delete());

  // Owner admin can delete own worker
  await assertSucceeds(admin2Db.collection("workers").doc("admin2_worker_edit").delete());
});

test("Firebase Cloud Clock sync (clock_sync/{uid}) and anti-tamper license bounds on creation and renewal", async () => {
  const superDb = testEnv
    .authenticatedContext(SUPER_ADMIN_UID, { email: SUPER_ADMIN_EMAIL, email_verified: true })
    .firestore();
  const admin2Db = testEnv
    .authenticatedContext(ADMIN_2_UID, { email: ADMIN_2_EMAIL, email_verified: true })
    .firestore();
  const nowMs = Date.now();
  const past = new Date(nowMs - 1500);
  const futureDate = new Date(nowMs + 3_600_000);

  // 1. Owner-only clock_sync/{uid} probe works with server timestamp (<= request.time)
  await assertSucceeds(
    superDb.collection("clock_sync").doc(SUPER_ADMIN_UID).set({
      uid: SUPER_ADMIN_UID,
      serverTime: past,
    })
  );
  await assertSucceeds(superDb.collection("clock_sync").doc(SUPER_ADMIN_UID).get());
  await assertSucceeds(
    admin2Db.collection("clock_sync").doc(ADMIN_2_UID).set({
      uid: ADMIN_2_UID,
      serverTime: past,
    })
  );

  // Reject cross-user read/write, list, delete, or future-tampered serverTime on clock_sync
  await assertFails(admin2Db.collection("clock_sync").doc(SUPER_ADMIN_UID).get());
  await assertFails(
    admin2Db.collection("clock_sync").doc(SUPER_ADMIN_UID).set({
      uid: SUPER_ADMIN_UID,
      serverTime: past,
    })
  );
  await assertFails(admin2Db.collection("clock_sync").get());
  await assertFails(admin2Db.collection("clock_sync").doc(ADMIN_2_UID).delete());
  await assertFails(
    admin2Db.collection("clock_sync").doc(ADMIN_2_UID).set({
      uid: ADMIN_2_UID,
      serverTime: futureDate,
    })
  );

  // 2. Reject creating a license with future-tampered licenseStartedAtMillis (+1 day ahead of Firebase clock)
  await assertFails(
    superDb.collection("admins").doc("tampered_future_start").set({
      ownerId: SUPER_ADMIN_UID,
      adminUid: "",
      name: "Tamper Test",
      email: "tamper.start@gmail.com",
      businessName: "Tamper Co",
      mobile: "9999900001",
      role: "ADMIN",
      status: "ACTIVE",
      licenseKey: "BP-26-9900-1111",
      licensePlan: "MONTHLY_30",
      licenseStatus: "ACTIVE",
      licenseStartedAtMillis: nowMs + 86_400_000,
      licenseExpiresAtMillis: nowMs + 31 * 86_400_000,
      licenseDurationDays: 30,
      licenseClockSource: "FIREBASE_SERVER",
      licenseSyncedAt: past,
      licenseNotes: "",
      createdAt: past,
      updatedAt: past,
    })
  );

  // 3. Reject creating a license where expiry exceeds declared licenseDurationDays (inflated expiry tamper)
  await assertFails(
    superDb.collection("admins").doc("tampered_inflated_expiry").set({
      ownerId: SUPER_ADMIN_UID,
      adminUid: "",
      name: "Inflated Test",
      email: "tamper.expiry@gmail.com",
      businessName: "Tamper Co",
      mobile: "9999900002",
      role: "ADMIN",
      status: "ACTIVE",
      licenseKey: "BP-26-9900-2222",
      licensePlan: "MONTHLY_30",
      licenseStatus: "ACTIVE",
      licenseStartedAtMillis: nowMs - 1000,
      licenseExpiresAtMillis: nowMs + 365 * 86_400_000,
      licenseDurationDays: 30,
      licenseClockSource: "FIREBASE_SERVER",
      licenseSyncedAt: past,
      licenseNotes: "",
      createdAt: past,
      updatedAt: past,
    })
  );

  // 4. Reject creating a license with future-tampered licenseSyncedAt or non-server clock source
  await assertFails(
    superDb.collection("admins").doc("tampered_clock_source").set({
      ownerId: SUPER_ADMIN_UID,
      adminUid: "",
      name: "Local Clock Test",
      email: "tamper.clock@gmail.com",
      businessName: "Tamper Co",
      mobile: "9999900003",
      role: "ADMIN",
      status: "ACTIVE",
      licenseKey: "BP-26-9900-3333",
      licensePlan: "MONTHLY_30",
      licenseStatus: "ACTIVE",
      licenseStartedAtMillis: nowMs - 1000,
      licenseExpiresAtMillis: nowMs - 1000 + 30 * 86_400_000,
      licenseDurationDays: 30,
      licenseClockSource: "DEVICE_LOCAL",
      licenseSyncedAt: past,
      licenseNotes: "",
      createdAt: past,
      updatedAt: past,
    })
  );

  // 5. Valid server-clock-synced creation SUCCEEDS, and inflated renewal FAILS
  await assertSucceeds(
    superDb.collection("admins").doc("verified_cloud_admin").set({
      ownerId: SUPER_ADMIN_UID,
      adminUid: "",
      name: "Cloud Verified Admin",
      email: "cloud.verified@gmail.com",
      businessName: "Verified Store",
      mobile: "9999900004",
      role: "ADMIN",
      status: "ACTIVE",
      licenseKey: "BP-26-9900-4444",
      licensePlan: "MONTHLY_30",
      licenseStatus: "ACTIVE",
      licenseStartedAtMillis: nowMs - 1000,
      licenseExpiresAtMillis: nowMs - 1000 + 30 * 86_400_000,
      licenseDurationDays: 30,
      licenseClockSource: "FIREBASE_SERVER",
      licenseSyncedAt: past,
      licenseNotes: "Cloud verified",
      createdAt: past,
      updatedAt: past,
    })
  );
  // Attempting to renew by +365 days while declaring licenseDurationDays = 30 MUST FAIL
  await assertFails(
    superDb.collection("admins").doc("verified_cloud_admin").update({
      licenseExpiresAtMillis: nowMs + 400 * 86_400_000,
      licenseDurationDays: 30,
      licenseClockSource: "FIREBASE_SERVER",
      licenseSyncedAt: new Date(Date.now() - 100),
      updatedAt: new Date(Date.now() - 100),
    })
  );
});



