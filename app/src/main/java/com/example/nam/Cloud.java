package com.example.nam;

import android.content.Context;
import android.content.SharedPreferences;

import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseNetworkException;
import com.google.firebase.Timestamp;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException;
import com.google.firebase.auth.FirebaseAuthInvalidUserException;
import com.google.firebase.auth.FirebaseAuthUserCollisionException;
import com.google.firebase.auth.FirebaseAuthWeakPasswordException;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.FirebaseFirestoreSettings;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.PersistentCacheSettings;
import com.google.firebase.firestore.QueryDocumentSnapshot;
import com.google.firebase.firestore.WriteBatch;

import org.json.JSONArray;
import org.json.JSONObject;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Accounts and pairing (Firebase Auth + Cloud Firestore). Everything here is optional: when the build has
 * no google-services.json, {@link #available} is false and the app works on this phone only.
 *
 * Firestore layout (see firestore.rules):
 *   users/{uid}            {email, name, role: "him" | "her"}          only the person themself
 *   couples/{coupleId}     {members: [himUid, herUid], owner, names{uid: name}, code, createdAt}
 *   invites/{code}         {coupleId, owner, expires}                   one-time code to join a couple
 */
public final class Cloud {
    public static final String HIM = "him", HER = "her";
    private static final String PREFS = "nam_cloud";
    /** Invite codes: no 0/O or 1/I/L, so they are easy to read out. */
    private static final String CODE_CHARS = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";
    private static final long INVITE_DAYS = 7;

    private static boolean configured = false;
    private static ListenerRegistration couplesReg;
    /** Called on the main thread whenever the list of partners changes. */
    public static Runnable onPartnersChanged;

    private Cloud() {}

    public interface Done { void done(String error); }               // error == null: it worked
    public interface Got<T> { void got(T value, String error); }

    /** One pairing (a private space shared by him and one partner). */
    public static final class Partner {
        public String coupleId, name, code;
        public boolean linked;
    }

    // ---------- setup ----------
    public static boolean available(Context c) {
        // FirebaseApp starts by itself when the build has google-services.json (BuildConfig.HAS_FIREBASE)
        return !FirebaseApp.getApps(c.getApplicationContext()).isEmpty();
    }

    static FirebaseFirestore db() {
        FirebaseFirestore db = FirebaseFirestore.getInstance();
        if (!configured) {
            configured = true;
            try {
                // Keep a copy on the phone so the app works offline; changes are sent when back online.
                db.setFirestoreSettings(new FirebaseFirestoreSettings.Builder()
                        .setLocalCacheSettings(PersistentCacheSettings.newBuilder().build()).build());
            } catch (IllegalStateException alreadyStarted) {
                // settings can only be set before first use; the default also keeps an offline copy
            }
        }
        return db;
    }

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static FirebaseUser user(Context c) {
        return available(c) ? FirebaseAuth.getInstance().getCurrentUser() : null;
    }

    public static boolean signedIn(Context c) { return user(c) != null; }

    public static String uid(Context c) {
        FirebaseUser u = user(c);
        return u == null ? null : u.getUid();
    }

    /** "him", "her", or "" when not signed in. */
    public static String role(Context c) { return signedIn(c) ? prefs(c).getString("role", "") : ""; }

    public static boolean isHer(Context c) { return HER.equals(role(c)); }

    public static String name(Context c) { return prefs(c).getString("name", ""); }

    // ---------- sign up / sign in ----------
    public static void signUp(Context c, String email, String password, String name, String role, Done done) {
        Context app = c.getApplicationContext();
        FirebaseAuth.getInstance().createUserWithEmailAndPassword(email.trim(), password)
                .addOnSuccessListener(res -> {
                    String uid = res.getUser().getUid();
                    Map<String, Object> u = new HashMap<>();
                    u.put("email", email.trim());
                    u.put("name", name.trim());
                    u.put("role", role);
                    db().collection("users").document(uid).set(u)
                            .addOnSuccessListener(x -> { cacheProfile(app, name.trim(), role); done.done(null); })
                            .addOnFailureListener(e -> done.done(message(e)));
                })
                .addOnFailureListener(e -> done.done(message(e)));
    }

    public static void signIn(Context c, String email, String password, Done done) {
        Context app = c.getApplicationContext();
        FirebaseAuth.getInstance().signInWithEmailAndPassword(email.trim(), password)
                .addOnSuccessListener(res -> db().collection("users").document(res.getUser().getUid()).get()
                        .addOnSuccessListener(d -> {
                            String role = d.getString("role");
                            if (role == null) role = HIM;
                            cacheProfile(app, d.getString("name") == null ? "" : d.getString("name"), role);
                            done.done(null);
                        })
                        .addOnFailureListener(e -> done.done(message(e))))
                .addOnFailureListener(e -> done.done(message(e)));
    }

    private static void cacheProfile(Context c, String name, String role) {
        prefs(c).edit().putString("name", name).putString("role", role).apply();
    }

    /**
     * Log out: stop sharing on this phone, forget the shared copies and the offline cache, sign out.
     * The data in the cloud stays; signing in again brings it back. The secret word is kept.
     */
    public static void signOut(Context c, Runnable done) {
        Context app = c.getApplicationContext();
        stopWatching();
        Sync.stopAll();
        for (Partner p : partners(app)) Store.dropSpace(app, p.coupleId);
        Store.setSpace(app, Store.LOCAL);
        Store.clearPartnerFlags(app);
        Sync.clearNotes(app);
        prefs(app).edit().clear().apply();
        if (!available(app)) { done.run(); return; }
        FirebaseAuth.getInstance().signOut();
        FirebaseFirestore db = db();
        db.terminate()
                .continueWithTask(t -> db.clearPersistence())
                .addOnCompleteListener(t -> { configured = false; done.run(); });
    }

    // ---------- partners ----------
    /** The pairings this account is in, as last seen (works offline). */
    public static List<Partner> partners(Context c) {
        List<Partner> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(prefs(c).getString("partners", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Partner p = new Partner();
                p.coupleId = o.getString("id");
                p.name = o.optString("name", "");
                p.code = o.optString("code", "");
                p.linked = o.optBoolean("linked");
                out.add(p);
            }
        } catch (Exception ignored) {
            // nothing cached yet
        }
        return out;
    }

    private static void savePartners(Context c, List<Partner> list) {
        JSONArray a = new JSONArray();
        try {
            for (Partner p : list) {
                a.put(new JSONObject().put("id", p.coupleId).put("name", p.name).put("code", p.code).put("linked", p.linked));
            }
        } catch (Exception ignored) {
            // cannot happen with plain strings
        }
        prefs(c).edit().putString("partners", a.toString()).apply();
    }

    /** Keep the partner list up to date while the app runs. Safe to call often. */
    public static void watch(Context c) {
        String uid = uid(c);
        if (uid == null || couplesReg != null) return;
        Context app = c.getApplicationContext();
        couplesReg = db().collection("couples").whereArrayContains("members", uid)
                .addSnapshotListener((snap, err) -> {
                    if (snap == null) return;
                    List<Partner> list = new ArrayList<>();
                    for (QueryDocumentSnapshot d : snap) list.add(partnerFrom(d, uid));
                    savePartners(app, list);
                    Sync.reconcile(app);
                    if (onPartnersChanged != null) onPartnersChanged.run();
                });
    }

    static void stopWatching() {
        if (couplesReg != null) couplesReg.remove();
        couplesReg = null;
    }

    @SuppressWarnings("unchecked")
    private static Partner partnerFrom(DocumentSnapshot d, String me) {
        Partner p = new Partner();
        p.coupleId = d.getId();
        List<String> members = (List<String>) d.get("members");
        Map<String, Object> names = (Map<String, Object>) d.get("names");
        p.code = d.getString("code") == null ? "" : d.getString("code");
        p.linked = members != null && members.size() >= 2;
        p.name = "";
        if (members != null && names != null) {
            for (String m : members) if (!m.equals(me) && names.get(m) != null) p.name = String.valueOf(names.get(m));
        }
        return p;
    }

    /** The data spaces on this phone: one per linked partner, or the phone-only space when there is none. */
    public static List<Partner> spaces(Context c) {
        List<Partner> out = new ArrayList<>();
        if (signedIn(c)) for (Partner p : partners(c)) if (p.linked) out.add(p);
        if (out.isEmpty()) {
            Partner local = new Partner();
            local.coupleId = Store.LOCAL;
            local.name = "";
            local.code = "";
            out.add(local);
        }
        return out;
    }

    /** Name to show for a space ("Partner" when she has not given one). */
    public static String label(Partner p) {
        return Store.LOCAL.equals(p.coupleId) ? "This phone" : p.name == null || p.name.isEmpty() ? "Partner" : p.name;
    }

    /**
     * End a pairing: everything shared in it is deleted from the cloud (and so from both phones),
     * then the space itself. A pairing that is still waiting just loses its code.
     */
    public static void unlink(Context c, Partner p, Done done) {
        Context app = c.getApplicationContext();
        FirebaseFirestore db = db();
        DocumentReference couple = db.collection("couples").document(p.coupleId);
        if (!p.linked) {
            WriteBatch b = db.batch();
            if (p.code != null && !p.code.isEmpty()) b.delete(db.collection("invites").document(p.code));
            b.delete(couple);
            b.commit().addOnSuccessListener(x -> { Sync.forget(app, p.coupleId); done.done(null); })
                    .addOnFailureListener(e -> done.done(message(e)));
            return;
        }
        List<com.google.android.gms.tasks.Task<com.google.firebase.firestore.QuerySnapshot>> gets = new ArrayList<>();
        for (String coll : new String[]{"cycle", "days", "intimacy"}) gets.add(couple.collection(coll).get(com.google.firebase.firestore.Source.SERVER));
        com.google.android.gms.tasks.Tasks.whenAllSuccess(gets)
                .continueWithTask(t -> {
                    List<com.google.android.gms.tasks.Task<Void>> commits = new ArrayList<>();
                    WriteBatch b = db.batch();
                    int n = 0;
                    for (Object o : t.getResult()) {
                        for (DocumentSnapshot d : ((com.google.firebase.firestore.QuerySnapshot) o).getDocuments()) {
                            if (n == 450) { commits.add(b.commit()); b = db.batch(); n = 0; }
                            b.delete(d.getReference());
                            n++;
                        }
                    }
                    commits.add(b.commit());
                    return com.google.android.gms.tasks.Tasks.whenAll(commits);
                })
                .continueWithTask(t -> {
                    if (!t.isSuccessful()) throw t.getException();
                    return couple.delete();
                })
                .addOnSuccessListener(x -> { Sync.forget(app, p.coupleId); done.done(null); })
                .addOnFailureListener(e -> done.done(message(e)));
    }

    /** He makes a new private space and gets the code she types on her phone to join it. */
    public static void invite(Context c, Got<String> done) {
        tryInvite(c, done, 3);
    }

    private static void tryInvite(Context c, Got<String> done, int triesLeft) {
        String uid = uid(c);
        if (uid == null) { done.got(null, "Sign in first."); return; }
        String code = newCode();
        FirebaseFirestore db = db();
        DocumentReference couple = db.collection("couples").document();
        Map<String, Object> cp = new HashMap<>();
        List<String> members = new ArrayList<>();
        members.add(uid);
        Map<String, Object> names = new HashMap<>();
        names.put(uid, name(c));
        cp.put("members", members);
        cp.put("owner", uid);
        cp.put("names", names);
        cp.put("code", code);
        cp.put("createdAt", FieldValue.serverTimestamp());
        Map<String, Object> inv = new HashMap<>();
        inv.put("coupleId", couple.getId());
        inv.put("owner", uid);
        inv.put("expires", new Timestamp(new Date(System.currentTimeMillis() + INVITE_DAYS * 86_400_000L)));
        WriteBatch b = db.batch();
        b.set(couple, cp);
        b.set(db.collection("invites").document(code), inv);
        b.commit()
                .addOnSuccessListener(x -> done.got(code, null))
                .addOnFailureListener(e -> {
                    // a code that is already taken is refused by the rules: try another one
                    if (triesLeft > 1 && !(e instanceof FirebaseNetworkException)) tryInvite(c, done, triesLeft - 1);
                    else done.got(null, message(e));
                });
    }

    /** She types his code: her account joins that private space. */
    public static void join(Context c, String rawCode, Done done) {
        String uid = uid(c);
        if (uid == null) { done.done("Sign in first."); return; }
        String code = rawCode.trim().toUpperCase(java.util.Locale.ROOT).replace(" ", "").replace("-", "");
        if (code.isEmpty()) { done.done("Type the code."); return; }
        if (isHer(c) && !partners(c).isEmpty()) { done.done("This phone is already linked."); return; }
        FirebaseFirestore db = db();
        db.collection("invites").document(code).get()
                .addOnSuccessListener(inv -> {
                    Timestamp exp = inv.getTimestamp("expires");
                    String cid = inv.getString("coupleId");
                    if (!inv.exists() || cid == null) { done.done("This code does not exist. Check it and try again."); return; }
                    if (exp != null && exp.toDate().getTime() < System.currentTimeMillis()) { done.done("This code has expired. Ask for a new one."); return; }
                    WriteBatch b = db.batch();
                    Map<String, Object> up = new HashMap<>();
                    up.put("members", FieldValue.arrayUnion(uid));
                    up.put("names." + uid, name(c));
                    up.put("joinCode", code);
                    b.update(db.collection("couples").document(cid), up);
                    b.delete(db.collection("invites").document(code));
                    b.commit()
                            .addOnSuccessListener(x -> done.done(null))
                            .addOnFailureListener(e -> done.done(e instanceof FirebaseNetworkException ? message(e)
                                    : "This code cannot be used any more. Ask for a new one."));
                })
                .addOnFailureListener(e -> done.done(message(e)));
    }

    static String newCode() {
        SecureRandom r = new SecureRandom();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 8; i++) sb.append(CODE_CHARS.charAt(r.nextInt(CODE_CHARS.length())));
        return sb.toString();
    }

    /** "ABCD-EFGH": easier to read out. */
    public static String pretty(String code) {
        return code != null && code.length() == 8 ? code.substring(0, 4) + "-" + code.substring(4) : code;
    }

    /** Short, plain messages for the screen. */
    static String message(Exception e) {
        android.util.Log.w("Nam", "cloud: " + e.getClass().getSimpleName() + ": " + e.getMessage());
        if (e instanceof FirebaseNetworkException) return "No internet connection. Try again when you are online.";
        if (e instanceof FirebaseAuthWeakPasswordException) return "Use a password with 6 or more characters.";
        if (e instanceof FirebaseAuthUserCollisionException) return "There is already an account with this email. Sign in instead.";
        if (e instanceof FirebaseAuthInvalidUserException || e instanceof FirebaseAuthInvalidCredentialsException) return "Wrong email or password.";
        return "Something went wrong. Try again.";
    }
}
