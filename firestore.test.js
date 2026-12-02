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
const ADMIN_2_EMAIL = "manager2@retail.com";
const WORKER_UID = "worker_alice_1";
const WORKER_EMAIL = "alice@shop.com";
const OTHER_UID = "intruder_bob_9";
const OTHER_EMAIL = "bob@other.com";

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

test("Single Super Admin manages Admins and global kill-switch; invited Active Admin manages Shops & Workers; deactivated Admin is blocked", async () => {
  const superDb = testEnv
    .authenticatedContext(SUPER_ADMIN_UID, { email: SUPER_ADMIN_EMAIL, email_verified: true })
    .firestore();
  const admin2Db = testEnv
    .authenticatedContext(ADMIN_2_UID, { email: ADMIN_2_EMAIL, email_verified: true })
    .firestore();
  const past = new Date(Date.now() - 2000);

  // Super Admin cannot register themselves as a duplicate sub-Admin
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
      createdAt: past,
      updatedAt: past,
    })
  );

  // Super Admin creates Admin 2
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
      email: "rogue@retail.com",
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

  // Super Admin CAN toggle global kill-switch
  await assertSucceeds(
    superDb.collection("app_config").doc("system").set({
      maintenanceMode: false,
      maintenanceMessage: "OK",
      backupEnabled: true,
      updatedBy: SUPER_ADMIN_UID,
      updatedAt: past,
    })
  );

  // Invited Admin 2 looks up their invite, claims UID, and binds admin_sessions/{uid}
  await assertSucceeds(
    admin2Db.collection("admins").where("email", "==", ADMIN_2_EMAIL).get()
  );
  await assertSucceeds(
    admin2Db.collection("admins").doc("admin_doc_2").update({
      adminUid: ADMIN_2_UID,
      updatedAt: new Date(Date.now() - 500),
    })
  );
  // Admin 2 cannot self-promote or change businessName in admins doc
  await assertFails(
    admin2Db.collection("admins").doc("admin_doc_2").update({
      role: "SUPER_ADMIN",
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

  // Active Admin 2 creates Workspace -> Shop -> Worker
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
      email: "ravi@retail.com",
      mobile: "9876543211",
      pin: "4321",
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

  // Super Admin can list all admins, workspaces, shops, workers across platform
  await assertSucceeds(superDb.collection("admins").get());
  await assertSucceeds(superDb.collection("workspaces").get());
  await assertSucceeds(superDb.collection("shops").get());
  await assertSucceeds(superDb.collection("workers").get());

  // Admin 2 CANNOT list unfiltered shops
  await assertFails(admin2Db.collection("shops").get());
  // Admin 2 CAN list their own shops
  await assertSucceeds(admin2Db.collection("shops").where("ownerId", "==", ADMIN_2_UID).get());

  // Super Admin deactivates Admin 2 -> Admin 2 immediately loses ability to add/update shops
  await assertSucceeds(
    superDb.collection("admins").doc("admin_doc_2").update({
      status: "INACTIVE",
      updatedAt: new Date(Date.now() - 300),
    })
  );
  await assertFails(
    admin2Db.collection("shops").doc("shop_admin2_2").set({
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
});

test("Super Admin shop, worker, catalog lifecycle + soft delete enforcement", async () => {
  const superDb = testEnv
    .authenticatedContext(SUPER_ADMIN_UID, { email: SUPER_ADMIN_EMAIL, email_verified: true })
    .firestore();
  const past = new Date(Date.now() - 2000);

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

  await assertSucceeds(
    superDb.collection("shops").doc("shop_1").set({
      ownerId: SUPER_ADMIN_UID,
      shopName: "Downtown Branch",
      address: "100 Main St",
      phone: "555-0100",
      status: "ACTIVE",
      memberUids: [SUPER_ADMIN_UID],
      memberEmails: [SUPER_ADMIN_EMAIL, WORKER_EMAIL],
      createdAt: past,
      updatedAt: past,
    })
  );

  await assertSucceeds(
    superDb.collection("workers").doc("worker_1").set({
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
    })
  );

  // Reject invalid 3-digit PIN
  await assertFails(
    superDb.collection("workers").doc("worker_bad_pin").set({
      ownerId: SUPER_ADMIN_UID,
      shopId: "shop_1",
      shopName: "Downtown Branch",
      workerUid: "",
      employeeId: "EMP02",
      name: "Bad Pin",
      email: "bad@shop.com",
      mobile: "9876543210",
      pin: "123",
      role: "WORKER",
      status: "ACTIVE",
      joiningDate: "2026-11-17",
      totalSales: 0,
      firstLoginDone: false,
      createdAt: past,
      updatedAt: past,
    })
  );

  // Create catalog item & verify hard delete is blocked (soft-delete only)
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
  await assertSucceeds(
    superDb.collection("catalog_items").doc("item_1").update({
      active: false,
      updatedAt: new Date(Date.now() - 500),
    })
  );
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
    await db.collection("sales").doc("sale_other_shop").set({
      ownerId: SUPER_ADMIN_UID,
      shopId: "shop_2",
      shopName: "Uptown Branch",
      workerId: "worker_2",
      workerUid: "other_worker_uid",
      workerName: "Other",
      billNumber: "INV-UPT-1001",
      itemName: "Uptown Package",
      category: "PACKAGES",
      quantity: 1,
      unitPrice: 900,
      discount: 0,
      amount: 900,
      paymentMode: "UPI",
      date: "2026-11-17",
      month: "2026-11",
      notes: "",
      shopMemberEmails: [SUPER_ADMIN_EMAIL],
      createdAt: past,
    });
  });

  // Spoofed unverified email must be rejected
  const spoofDb = testEnv
    .authenticatedContext(OTHER_UID, { email: WORKER_EMAIL, email_verified: false })
    .firestore();
  await assertFails(spoofDb.collection("workers").doc("worker_1").get());
  await assertFails(spoofDb.collection("shops").doc("shop_1").get());

  // Unverified Super Admin email must be rejected too
  const spoofSuperDb = testEnv
    .authenticatedContext(OTHER_UID, { email: SUPER_ADMIN_EMAIL, email_verified: false })
    .firestore();
  await assertFails(spoofSuperDb.collection("admins").get());

  // Verified worker Alice can claim UID & save first-login photo, cannot change shopId or role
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
  await assertFails(
    aliceDb.collection("workers").doc("worker_1").update({
      role: "ADMIN",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Alice can create a sale in her assigned shop_1, but NOT in shop_2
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

  // Outsider Bob cannot read or create anything
  const bobDb = testEnv
    .authenticatedContext(OTHER_UID, { email: OTHER_EMAIL, email_verified: true })
    .firestore();
  await assertFails(bobDb.collection("shops").doc("shop_1").get());
  await assertFails(bobDb.collection("sales").doc("sale_1").get());
  await assertFails(bobDb.collection("admins").get());
  await assertFails(
    bobDb.collection("admin_sessions").doc(OTHER_UID).set({
      uid: OTHER_UID,
      adminDocId: "nonexistent",
      email: OTHER_EMAIL,
      createdAt: past,
      updatedAt: past,
    })
  );
  await assertFails(
    bobDb.collection("workspaces").doc(OTHER_UID).set({
      ownerId: OTHER_UID,
      ownerName: "Bob",
      ownerEmail: OTHER_EMAIL,
      businessName: "Unauthorized Org",
      maintenanceMode: false,
      maintenanceMessage: "OK",
      createdAt: past,
      updatedAt: past,
    })
  );
});
