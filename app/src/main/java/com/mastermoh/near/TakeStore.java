package com.mastermoh.near;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Stores recorded takes grouped by script ID in private preferences. */
final class TakeStore {
    static final class Take {
        final String id;
        final String scriptId;
        final String uri;
        final long createdAt;
        final long durationMs;
        boolean favorite;

        Take(String id, String scriptId, String uri, long createdAt, long durationMs, boolean favorite) {
            this.id = id; this.scriptId = scriptId; this.uri = uri;
            this.createdAt = createdAt; this.durationMs = durationMs; this.favorite = favorite;
        }
    }

    private final SharedPreferences prefs;
    private final SharedPreferences legacy;
    private final List<Take> takes = new ArrayList<>();

    TakeStore(Context context) {
        prefs = context.getSharedPreferences("takes", Context.MODE_PRIVATE);
        legacy = context.getSharedPreferences("recordings", Context.MODE_PRIVATE);
        try {
            JSONArray data = new JSONArray(prefs.getString("items", "[]"));
            for (int i = 0; i < data.length(); i++) {
                JSONObject o = data.getJSONObject(i);
                takes.add(new Take(o.getString("id"), o.optString("scriptId"), o.getString("uri"),
                        o.optLong("createdAt"), o.optLong("durationMs"), o.optBoolean("favorite")));
            }
        } catch (JSONException ignored) { }
    }

    List<Take> forScript(String scriptId) {
        List<Take> result = new ArrayList<>();
        for (Take t : takes) {
            if (scriptId == null || scriptId.isEmpty() || scriptId.equals(t.scriptId)) result.add(t);
        }
        return result;
    }

    int countForScript(String scriptId) {
        int count = 0;
        for (Take t : takes) if (scriptId.equals(t.scriptId)) count++;
        return count;
    }

    boolean hasAny(String scriptId) {
        if (!forScript(scriptId).isEmpty()) return true;
        return !legacy.getString("last", "").isEmpty();
    }

    Take add(String scriptId, String uri, long durationMs) {
        Take take = new Take(UUID.randomUUID().toString(), scriptId, uri, System.currentTimeMillis(), durationMs, false);
        takes.add(0, take);
        save();
        legacy.edit().putString("last", uri).apply();
        return take;
    }

    boolean toggleFavorite(String id) {
        for (Take t : takes) {
            if (t.id.equals(id)) { t.favorite = !t.favorite; save(); return t.favorite; }
        }
        return false;
    }

    void delete(Context context, String id) {
        Take target = null;
        for (Take t : takes) if (t.id.equals(id)) { target = t; break; }
        if (target == null) return;
        takes.remove(target);
        save();
        deleteMedia(context, target.uri);
        if (takes.isEmpty()) legacy.edit().remove("last").apply();
        else legacy.edit().putString("last", takes.get(0).uri).apply();
    }

    static void deleteMedia(Context context, String uriString) {
        if (uriString == null || uriString.isEmpty()) return;
        try {
            Uri uri = Uri.parse(uriString);
            if ("file".equals(uri.getScheme()) && uri.getPath() != null) {
                new File(uri.getPath()).delete();
            } else {
                context.getContentResolver().delete(uri, null, null);
            }
        } catch (RuntimeException ignored) { }
    }

    private void save() {
        JSONArray data = new JSONArray();
        for (Take t : takes) {
            JSONObject o = new JSONObject();
            try {
                o.put("id", t.id).put("scriptId", t.scriptId).put("uri", t.uri)
                        .put("createdAt", t.createdAt).put("durationMs", t.durationMs).put("favorite", t.favorite);
            } catch (JSONException impossible) { throw new IllegalStateException(impossible); }
            data.put(o);
        }
        prefs.edit().putString("items", data.toString()).apply();
    }
}
