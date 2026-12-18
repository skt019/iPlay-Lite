package com.buddyapps.iplaylite;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Persists user-created video playlists in SharedPreferences as JSON.
 */
public class PlaylistStore {
    private static final String PREFS = "atmos_playlists_prefs";
    private static final String KEY_PLAYLISTS = "playlists_json";

    public static final String ID_FAVOURITE = "favorites";
    public static final String ID_MOVIE = "smart_movies";
    public static final String ID_SHORT = "smart_shorts";
    public static final String ID_PRIVATE = "private_vault";

    public static class Playlist {
        public String id;
        public String name;
        public String subtitle;
        public boolean isSmart;
        public long createdAt;
        public final List<String> videoUris = new ArrayList<>();
    }

    private final SharedPreferences prefs;

    public PlaylistStore(Context context) {
        this.prefs = context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        ensureDefaultFavorites();
    }

    private void ensureDefaultFavorites() {
        getAll();
    }

    public synchronized List<Playlist> getAll() {
        List<Playlist> result = new ArrayList<>();
        String raw = prefs.getString(KEY_PLAYLISTS, "[]");
        boolean hasFav = false;
        boolean needsSave = !prefs.contains(KEY_PLAYLISTS);
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject obj = arr.getJSONObject(i);
                Playlist p = new Playlist();
                p.id = obj.optString("id", UUID.randomUUID().toString());
                p.name = obj.optString("name", "Playlist");
                if (ID_FAVOURITE.equals(p.id)) {
                    hasFav = true;
                    if ("Favorites".equals(p.name)) {
                        p.name = "Favourite";
                        needsSave = true;
                    }
                }
                p.createdAt = obj.optLong("createdAt", System.currentTimeMillis());
                JSONArray uris = obj.optJSONArray("uris");
                if (uris != null) {
                    for (int j = 0; j < uris.length(); j++) {
                        String u = uris.optString(j, "");
                        if (!u.isEmpty()) p.videoUris.add(u);
                    }
                }
                result.add(p);
            }
        } catch (JSONException ignored) {
            needsSave = true;
        }
        if (!hasFav) {
            Playlist fav = new Playlist();
            fav.id = ID_FAVOURITE;
            fav.name = "Favourite";
            fav.createdAt = System.currentTimeMillis();
            result.add(0, fav);
            needsSave = true;
        }
        if (needsSave) {
            saveAll(result);
        }
        return result;
    }

    public synchronized void saveAll(List<Playlist> list) {
        JSONArray arr = new JSONArray();
        for (Playlist p : list) {
            try {
                JSONObject obj = new JSONObject();
                obj.put("id", p.id);
                obj.put("name", p.name);
                obj.put("createdAt", p.createdAt);
                JSONArray uris = new JSONArray();
                for (String u : p.videoUris) {
                    uris.put(u);
                }
                obj.put("uris", uris);
                arr.put(obj);
            } catch (JSONException ignored) {
            }
        }
        prefs.edit().putString(KEY_PLAYLISTS, arr.toString()).apply();
    }

    public synchronized Playlist createPlaylist(String name) {
        List<Playlist> list = getAll();
        Playlist p = new Playlist();
        p.id = UUID.randomUUID().toString();
        p.name = name.trim();
        p.createdAt = System.currentTimeMillis();
        list.add(p);
        saveAll(list);
        return p;
    }

    public synchronized void renamePlaylist(String id, String newName) {
        List<Playlist> list = getAll();
        for (Playlist p : list) {
            if (p.id.equals(id)) {
                p.name = newName.trim();
                break;
            }
        }
        saveAll(list);
    }

    public synchronized void deletePlaylist(String id) {
        if (ID_FAVOURITE.equals(id)) return;
        List<Playlist> list = getAll();
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).id.equals(id)) {
                list.remove(i);
                break;
            }
        }
        saveAll(list);
    }

    public synchronized boolean addVideoToPlaylist(String playlistId, String videoUri) {
        if (playlistId == null || videoUri == null || videoUri.isEmpty()) return false;
        List<Playlist> list = getAll();
        for (Playlist p : list) {
            if (p.id.equals(playlistId)) {
                if (!p.videoUris.contains(videoUri)) {
                    p.videoUris.add(videoUri);
                    saveAll(list);
                    return true;
                }
                return false;
            }
        }
        if (ID_FAVOURITE.equals(playlistId)) {
            Playlist fav = new Playlist();
            fav.id = ID_FAVOURITE;
            fav.name = "Favourite";
            fav.createdAt = System.currentTimeMillis();
            fav.videoUris.add(videoUri);
            list.add(0, fav);
            saveAll(list);
            return true;
        }
        return false;
    }

    public synchronized void removeVideoFromPlaylist(String playlistId, String videoUri) {
        List<Playlist> list = getAll();
        for (Playlist p : list) {
            if (p.id.equals(playlistId)) {
                p.videoUris.remove(videoUri);
                saveAll(list);
                break;
            }
        }
    }

    public synchronized void removeUrisFromAllPlaylists(List<String> uris) {
        if (uris == null || uris.isEmpty()) return;
        List<Playlist> list = getAll();
        boolean changed = false;
        for (Playlist p : list) {
            if (p.videoUris.removeAll(uris)) {
                changed = true;
            }
        }
        if (changed) saveAll(list);
    }
}
