package com.example.nam;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.firestore.CollectionReference;
import com.google.firebase.firestore.DocumentChange;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.QuerySnapshot;
import com.google.firebase.firestore.Source;
import com.google.firebase.firestore.WriteBatch;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Keeps each shared space the same on both phones. The phone's own copy (Store) is always the one the app
 * shows, so everything works offline; Firestore keeps its own offline queue and sends when online.
 *
 * - A change on this phone: the documents that differ from what was last sent are written.
 * - A change on the partner's phone: it arrives through a listener and is put into the local copy.
 * - The first time a space is opened on a phone, the shared copy and this phone's data are joined
 *   (nothing is lost), then sent.
 */
public final class Sync {
    private static final String PREFS = "nam_sync";
    private static final String[] COLLS = {"cycle", "days", "intimacy"};
    private static final long SEND_DELAY_MS = 1500;

    private static final Map<String, List<ListenerRegistration>> listening = new HashMap<>();
    private static final Set<String> starting = new HashSet<>();
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static final Set<String> waiting = new HashSet<>();
    /** Called on the main thread when the partner's phone changed something. */
    public static Runnable onRemoteChange;

    private Sync() {}

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static boolean active(Context c) { return Cloud.signedIn(c); }

    // ---------- which spaces to keep in step ----------
    /** Match the spaces on this phone to the linked pairings. Called whenever the partner list changes. */
    static void reconcile(Context c) {
        if (!active(c)) return;
        Context app = c.getApplicationContext();
        Set<String> linked = new HashSet<>();
        for (Cloud.Partner p : Cloud.partners(app)) if (p.linked) linked.add(p.coupleId);
        for (String cid : linked) start(app, cid);
        // pairings that are gone: stop and forget their copy on this phone
        for (String cid : new ArrayList<>(listening.keySet())) if (!linked.contains(cid)) forget(app, cid);
        String now = Store.space(app);
        if (!Store.LOCAL.equals(now) && !linked.contains(now) && !starting.contains(now)) {
            Store.setSpace(app, linked.isEmpty() ? Store.LOCAL : linked.iterator().next());
            if (onRemoteChange != null) onRemoteChange.run();
        }
    }

    private static void start(Context c, String cid) {
        if (listening.containsKey(cid) || starting.contains(cid)) return;
        if (prefs(c).getBoolean("joined_" + cid, false)) { listen(c, cid); return; }
        starting.add(cid);
        firstTime(c, cid);
    }

    /** Stop following a space and remove its copy from this phone. */
    static void forget(Context c, String cid) {
        List<ListenerRegistration> regs = listening.remove(cid);
        if (regs != null) for (ListenerRegistration r : regs) r.remove();
        starting.remove(cid);
        if (Cloud.isHer(c) && Store.hasSpace(c, cid)) {
            // her own periods and day logs stay on her phone; the Intimacy entries go with the pairing
            AppData mine = Store.dataOf(c, cid), keep = SyncModel.merge(Store.dataOf(c, Store.LOCAL), mine);
            keep.enc.clear();
            Store.putLocal(c, Store.LOCAL, keep);
        }
        Store.dropSpace(c, cid);
        prefs(c).edit().remove("sent_" + cid).remove("joined_" + cid).apply();
    }

    /** Stop everything (signing out). */
    static void stopAll() {
        for (List<ListenerRegistration> regs : listening.values()) for (ListenerRegistration r : regs) r.remove();
        listening.clear();
        starting.clear();
        waiting.clear();
    }

    private static CollectionReference coll(String cid, String name) {
        return Cloud.db().collection("couples").document(cid).collection(name);
    }

    private static DocumentReference ref(String cid, String path) {
        String[] p = path.split("/", 2);
        return coll(cid, p[0]).document(p[1]);
    }

    // ---------- first time on this phone ----------
    private static void firstTime(Context c, String cid) {
        List<Task<QuerySnapshot>> gets = new ArrayList<>();
        // straight from the server: joining with an empty offline copy could overwrite the partner's data
        for (String name : COLLS) gets.add(coll(cid, name).get(Source.SERVER));
        Tasks.whenAllSuccess(gets)
                .addOnSuccessListener(results -> {
                    AppData shared = new AppData();
                    for (Object o : results) for (DocumentSnapshot d : ((QuerySnapshot) o).getDocuments()) {
                        String json = d.getString("json");
                        if (json != null) SyncModel.apply(shared, d.getReference().getParent().getId() + "/" + d.getId(), json);
                    }
                    shared.sortEnc();
                    AppData mine = Store.hasSpace(c, cid) ? Store.dataOf(c, cid) : new AppData();
                    // the data kept on this phone before it was linked goes to the first pairing only
                    boolean takeLocal = !prefs(c).getBoolean("local_moved", false);
                    if (takeLocal) mine = SyncModel.merge(mine, Store.dataOf(c, Store.LOCAL));
                    AppData joined = SyncModel.merge(shared, mine);
                    Map<String, String> sharedMarks = new HashMap<>();
                    for (Map.Entry<String, String> e : SyncModel.pieces(shared).entrySet()) sharedMarks.put(e.getKey(), SyncModel.mark(e.getValue()));
                    Store.putLocal(c, cid, joined);
                    saveSent(c, cid, sharedMarks);
                    SharedPreferences.Editor ed = prefs(c).edit().putBoolean("joined_" + cid, true);
                    if (takeLocal) {
                        ed.putBoolean("local_moved", true);
                        // the reminder switches set before linking now belong to this partner
                        for (String k : new String[]{Reminders.K_LOG, Reminders.K_WINDOW, Reminders.K_PERIOD}) {
                            if (Store.flag(c, k)) Store.setFlag(c, Reminders.key(k, cid), true);
                        }
                        Store.putLocal(c, Store.LOCAL, new AppData()); // it now lives in the shared space
                    }
                    ed.apply();
                    if (Store.LOCAL.equals(Store.space(c))) Store.setSpace(c, cid);
                    starting.remove(cid);
                    send(c, cid);
                    listen(c, cid);
                    if (onRemoteChange != null) onRemoteChange.run();
                })
                .addOnFailureListener(e -> {
                    starting.remove(cid); // offline: try again next time the app opens
                });
    }

    // ---------- partner's changes ----------
    private static void listen(Context c, String cid) {
        List<ListenerRegistration> regs = new ArrayList<>();
        for (String name : COLLS) {
            regs.add(coll(cid, name).addSnapshotListener((snap, err) -> {
                if (snap == null) return;
                boolean changed = false;
                Map<String, String> sent = loadSent(c, cid);
                AppData d = Store.dataOf(c, cid);
                for (DocumentChange ch : snap.getDocumentChanges()) {
                    String path = name + "/" + ch.getDocument().getId();
                    if (ch.getType() == DocumentChange.Type.REMOVED) {
                        changed |= SyncModel.apply(d, path, null);
                        sent.remove(path);
                    } else {
                        String json = ch.getDocument().getString("json");
                        if (json == null) continue;
                        changed |= SyncModel.apply(d, path, json);
                        sent.put(path, SyncModel.mark(json));
                    }
                }
                saveSent(c, cid, sent);
                if (changed) {
                    Store.saveLocal(c, cid);
                    if (onRemoteChange != null && cid.equals(Store.space(c))) onRemoteChange.run();
                }
            }));
        }
        listening.put(cid, regs);
    }

    // ---------- this phone's changes ----------
    /** The data of a shared space changed on this phone: send it soon (typing a note saves often). */
    static void changed(Context c, String cid) {
        if (!active(c) || !prefs(c).getBoolean("joined_" + cid, false)) return;
        Context app = c.getApplicationContext();
        if (!waiting.add(cid)) return;
        main.postDelayed(() -> { waiting.remove(cid); send(app, cid); }, SEND_DELAY_MS);
    }

    private static void send(Context c, String cid) {
        String uid = Cloud.uid(c);
        if (uid == null) return;
        Map<String, String> sent = loadSent(c, cid);
        Map<String, String> todo = SyncModel.diff(SyncModel.pieces(Store.dataOf(c, cid)), sent);
        if (todo.isEmpty()) return;
        FirebaseFirestore db = Cloud.db();
        WriteBatch b = db.batch();
        int n = 0;
        for (Map.Entry<String, String> e : todo.entrySet()) {
            if (n == 450) { b.commit(); b = db.batch(); n = 0; } // a batch holds at most 500 writes
            if (e.getValue() == null) {
                b.delete(ref(cid, e.getKey()));
                sent.remove(e.getKey());
            } else {
                Map<String, Object> doc = new HashMap<>();
                doc.put("json", e.getValue());
                doc.put("by", uid);
                doc.put("at", FieldValue.serverTimestamp());
                b.set(ref(cid, e.getKey()), doc);
                sent.put(e.getKey(), SyncModel.mark(e.getValue()));
            }
            n++;
        }
        b.commit(); // offline: Firestore keeps it and sends it later
        saveSent(c, cid, sent);
    }

    // ---------- what was sent ----------
    private static Map<String, String> loadSent(Context c, String cid) {
        Map<String, String> out = new HashMap<>();
        try {
            JSONObject o = new JSONObject(prefs(c).getString("sent_" + cid, "{}"));
            for (Iterator<String> it = o.keys(); it.hasNext(); ) {
                String k = it.next();
                out.put(k, o.getString(k));
            }
        } catch (Exception ignored) {
            // start fresh
        }
        return out;
    }

    private static void saveSent(Context c, String cid, Map<String, String> sent) {
        prefs(c).edit().putString("sent_" + cid, new JSONObject(sent).toString()).apply();
    }

    /** Forget all sync notes on this phone (signing out). */
    static void clearNotes(Context c) {
        prefs(c).edit().clear().apply();
    }
}
