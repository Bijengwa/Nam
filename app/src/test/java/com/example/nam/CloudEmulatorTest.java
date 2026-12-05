package com.example.nam;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assume.assumeTrue;

import android.content.Context;

import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.Source;

import org.junit.BeforeClass;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.shadows.ShadowLooper;

import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * End-to-end check of sign-up, invite code, joining and sharing against the local Firebase emulators.
 * Skipped unless the environment has NAM_EMULATOR=1, e.g. from firestore-tests/:
 *   npx firebase emulators:exec --only auth,firestore "cd .. && NAM_EMULATOR=1 ./gradlew testDebugUnitTest --tests '*CloudEmulatorTest'"
 */
@RunWith(RobolectricTestRunner.class)
public class CloudEmulatorTest {
    private static Context c;

    @BeforeClass
    public static void onlyWithEmulator() {
        assumeTrue("set NAM_EMULATOR=1 to run", "1".equals(System.getenv("NAM_EMULATOR")));
    }

    static void waitFor(BooleanSupplier ok, String what) throws InterruptedException {
        long end = System.currentTimeMillis() + 20_000;
        while (!ok.getAsBoolean()) {
            if (System.currentTimeMillis() > end) throw new AssertionError("timed out: " + what);
            ShadowLooper.idleMainLooper(30, java.util.concurrent.TimeUnit.MILLISECONDS); // also moves the clock
            Thread.sleep(30);
        }
    }

    static String await(Consumer<Cloud.Done> call, String what) throws InterruptedException {
        AtomicReference<String> err = new AtomicReference<>("pending");
        call.accept(err::set);
        waitFor(() -> !"pending".equals(err.get()), what);
        return err.get();
    }

    static void settle(long ms) throws InterruptedException {
        long end = System.currentTimeMillis() + ms;
        while (System.currentTimeMillis() < end) { ShadowLooper.idleMainLooper(30, java.util.concurrent.TimeUnit.MILLISECONDS); Thread.sleep(30); }
    }

    static int countOnServer(String cid, String coll) throws InterruptedException {
        AtomicReference<Integer> n = new AtomicReference<>();
        FirebaseFirestore.getInstance().collection("couples").document(cid).collection(coll).get(Source.SERVER)
                .addOnSuccessListener(s -> n.set(s.size())).addOnFailureListener(e -> n.set(-1));
        waitFor(() -> n.get() != null, "read " + coll);
        return n.get();
    }

    /** Writes reach the server a moment after they are made. */
    static int eventually(String cid, String coll, int want) throws InterruptedException {
        int n = -2;
        for (int i = 0; i < 20 && n != want; i++) { settle(500); n = countOnServer(cid, coll); }
        return n;
    }

    static void setUpFirebase() {
        org.robolectric.shadows.ShadowLog.stream = System.out;
        c = RuntimeEnvironment.getApplication();
        if (FirebaseApp.getApps(c).isEmpty()) {
            FirebaseApp.initializeApp(c, new FirebaseOptions.Builder().setProjectId("nam-test")
                    .setApplicationId("1:123456789012:android:0123456789abcdef")
                    .setApiKey("AIzaSyDUMMYDUMMYDUMMYDUMMYDUMMYDUMMYDUMM").build());
            FirebaseAuth.getInstance().useEmulator("127.0.0.1", 9099);
            FirebaseFirestore.getInstance().useEmulator("127.0.0.1", 8080);
        }
    }

    /** The same test process plays both phones, one after the other. */
    static void switchPhone() {
        Cloud.stopWatching();
        Sync.stopAll();
        FirebaseAuth.getInstance().signOut();
        // a different phone has none of this phone's notes or copies
        for (Cloud.Partner p : Cloud.partners(c)) Store.dropSpace(c, p.coupleId);
        Store.dropSpace(c, Store.LOCAL);
        for (String f : new String[]{"nam_cloud", "nam_sync", "nam_private"}) c.getSharedPreferences(f, Context.MODE_PRIVATE).edit().clear().commit();
    }

    @Test
    public void twoPhonesLinkAndShare() throws Exception {
        setUpFirebase();
        Store.unlocked = true;
        String run = Long.toString(System.currentTimeMillis(), 36);

        // his phone: account and an invite code
        assertNull(await(d -> Cloud.signUp(c, "him" + run + "@test.dev", "secret1", "D", Cloud.HIM, d), "him sign up"));
        AtomicReference<String> code = new AtomicReference<>();
        AtomicReference<String> codeErr = new AtomicReference<>();
        Cloud.invite(c, (v, e) -> { codeErr.set(e); code.set(v == null ? "" : v); });
        waitFor(() -> code.get() != null, "invite");
        assertNull(codeErr.get());
        Cloud.watch(c);
        waitFor(() -> Cloud.partners(c).size() == 1, "partner list");
        assertFalse(Cloud.partners(c).get(0).linked);

        // her phone, with her own data from before: a wrong code, then his code
        switchPhone();
        AppData hers = new AppData();
        for (int i = 0; i < 4; i++) hers.days.add(CycleLogic.dayOf(2026, 10, 23 + i));
        hers.logFor(CycleLogic.dayOf(2026, 10, 24)).mood = "Calm";
        Store.setSpace(c, Store.LOCAL);
        Store.replace(c, hers);
        assertNull(await(d -> Cloud.signUp(c, "her" + run + "@test.dev", "secret2", "N", Cloud.HER, d), "her sign up"));
        assertEquals("This code does not exist. Check it and try again.", await(d -> Cloud.join(c, "ZZZZ-ZZZZ", d), "bad code"));
        assertNull(await(d -> Cloud.join(c, Cloud.pretty(code.get()).toLowerCase(), d), "join"));
        Cloud.watch(c);
        waitFor(() -> !Cloud.partners(c).isEmpty() && Cloud.partners(c).get(0).linked, "linked on her phone");
        String cid = Cloud.partners(c).get(0).coupleId;
        assertEquals("D", Cloud.partners(c).get(0).name);
        // on first link her data moves into the shared space and is sent
        waitFor(() -> cid.equals(Store.space(c)) && Store.dataOf(c, cid).days.size() == 4, "first merge on her phone");
        assertEquals(0, Store.dataOf(c, Store.LOCAL).days.size());
        assertEquals(1, eventually(cid, "cycle", 1));
        assertEquals(1, eventually(cid, "days", 1));
        // a later change of hers is sent too
        Store.data(c).logFor(CycleLogic.dayOf(2026, 10, 25)).mood = "Happy";
        Store.save(c);
        assertEquals(2, eventually(cid, "days", 2));

        // his phone, with the history he typed before linking: both are joined
        switchPhone();
        AppData his = new AppData();
        for (int i = 0; i < 5; i++) his.days.add(CycleLogic.dayOf(2026, 9, 23 + i));
        his.enc.add(new Encounter(CycleLogic.dayOf(2026, 11, 1), 22 * 60, Encounter.PROT_YES, "x"));
        Store.setSpace(c, Store.LOCAL);
        Store.replace(c, his);
        assertNull(await(d -> Cloud.signIn(c, "him" + run + "@test.dev", "secret1", d), "him sign in"));
        assertEquals(Cloud.HIM, Cloud.role(c));
        Cloud.watch(c);
        waitFor(() -> cid.equals(Store.space(c)) && Store.dataOf(c, cid).days.size() == 9, "first merge on his phone");
        assertEquals("Calm", Store.data(c).logs.get(CycleLogic.dayOf(2026, 10, 24)).mood);
        assertEquals("Happy", Store.data(c).logs.get(CycleLogic.dayOf(2026, 10, 25)).mood);
        assertEquals(1, Store.data(c).enc.size());
        assertEquals(1, eventually(cid, "intimacy", 1));
        Store.data(c).enc.add(new Encounter(CycleLogic.dayOf(2026, 11, 2), 23 * 60, Encounter.PROT_NO, null));
        Store.save(c);
        assertEquals(2, eventually(cid, "intimacy", 2));
        Store.data(c).enc.remove(0);
        Store.save(c);
        assertEquals(1, eventually(cid, "intimacy", 1));

        // a third person cannot read the space
        switchPhone();
        assertNull(await(d -> Cloud.signUp(c, "x" + run + "@test.dev", "secret3", "X", Cloud.HER, d), "x sign up"));
        assertEquals(-1, countOnServer(cid, "days"));
    }
}
