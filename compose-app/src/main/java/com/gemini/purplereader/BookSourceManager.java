package com.gemini.purplereader;

import android.content.Context;
import android.content.SharedPreferences;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;

/**
 * Manages built-in (Fanqie, Classic, 11 MyACG, 2 Venera) and user-imported Legado JSON sources.
 */
public final class BookSourceManager {
    static final String KIND_BUILTIN = "builtin";
    static final String KIND_MYACG = "myacg";
    static final String KIND_VENERA = "venera";
    static final String KIND_LEGADO = "legado";

    public static final class ManagedSource {
        final String id;
        final String name;
        final String kind;
        final String baseUrl;
        final String desc;
        final boolean isComic;
        final boolean runnable;
        final String rawJson; // for Legado sources

        ManagedSource(String id, String name, String kind, String baseUrl, String desc,
                      boolean isComic, boolean runnable, String rawJson) {
            this.id = id;
            this.name = name;
            this.kind = kind;
            this.baseUrl = baseUrl;
            this.desc = desc;
            this.isComic = isComic;
            this.runnable = runnable;
            this.rawJson = rawJson;
        }
    }

    private static final String PREFS = "purple_reader_sources";
    private final Context ctx;
    private final SharedPreferences prefs;
    private List<ManagedSource> cachedAssetSources;

    BookSourceManager(Context ctx) {
        this.ctx = ctx.getApplicationContext();
        this.prefs = this.ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    boolean isEnabled(String id) {
        boolean defaultOn = id == null || (!id.startsWith("venera_") && !"myacg_1652592780".equals(id));
        return prefs.getBoolean("en_" + id, defaultOn);
    }

    void setEnabled(String id, boolean enabled) {
        prefs.edit().putBoolean("en_" + id, enabled).apply();
    }

    List<ManagedSource> allSources() {
        List<ManagedSource> out = new ArrayList<>();
        // Core built-in sources
        out.add(new ManagedSource(Models.SRC_FQ_NOVEL, "番茄小说", KIND_BUILTIN, "fqapi://novel",
            "在线直读 · 官方朗读与下载", false, true, null));
        out.add(new ManagedSource(Models.SRC_FQ_MANGA, "番茄漫画", KIND_BUILTIN, "fqapi://manga",
            "在线漫画 · 竖滑阅读", true, true, null));

        // User-imported Legado JSON sources
        out.addAll(legadoSources());

        if (cachedAssetSources == null) {
            List<ManagedSource> parsed = new ArrayList<>();
            // 11 MyACG JS sources from assets/myacg/index.json
            try {
                JSONArray arr = new JSONArray(readAsset("myacg/index.json"));
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.optJSONObject(i);
                    if (o == null) continue;
                    String id = "myacg_" + o.optString("id");
                    String name = o.optString("name", "MyACG 书源");
                    String base = o.optString("baseUrl", "");
                    int type = o.optInt("type", 4);
                    boolean comic = (type == 2);
                    String desc = (comic ? "漫画 · " : "小说 · ") + "MyACG JS 脚本 · " + o.optString("author", "");
                    parsed.add(new ManagedSource(id, name, KIND_MYACG, base, desc, comic, false, o.toString()));
                }
            } catch (Throwable ignored) {}

            // 2 Venera JS sources from assets/venera_defaults/index.json
            try {
                JSONArray arr = new JSONArray(readAsset("venera_defaults/index.json"));
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.optJSONObject(i);
                    if (o == null) continue;
                    String key = o.optString("key", "v_" + i);
                    String name = o.optString("name", "Venera 书源");
                    String ver = o.optString("version", "");
                    String desc = "漫画 · Venera JS 脚本 · v" + ver;
                    parsed.add(new ManagedSource("venera_" + key, name, KIND_VENERA, "", desc, true, false, o.toString()));
                }
            } catch (Throwable ignored) {}
            cachedAssetSources = parsed;
        }
        out.addAll(cachedAssetSources);

        return out;
    }

    List<ManagedSource> legadoSources() {
        List<ManagedSource> out = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(prefs.getString("legado_json", "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                String url = o.optString("bookSourceUrl", "");
                String name = o.optString("bookSourceName", url);
                if (url.isEmpty() && name.isEmpty()) continue;
                String id = "legado_" + Math.abs((url + name).hashCode());
                String group = o.optString("bookSourceGroup", "");
                String desc = "Legado JSON" + (group.isEmpty() ? "" : " · " + group);
                out.add(new ManagedSource(id, name, KIND_LEGADO, url, desc, false, true, o.toString()));
            }
        } catch (Throwable ignored) {}
        return out;
    }

    ManagedSource findById(String id) {
        if (id == null) return null;
        for (ManagedSource s : allSources()) {
            if (s.id.equals(id)) return s;
        }
        return null;
    }

    int importLegadoJsonString(String jsonText) throws Exception {
        String trimmed = jsonText.trim();
        JSONArray incoming;
        if (trimmed.startsWith("[")) {
            incoming = new JSONArray(trimmed);
        } else if (trimmed.startsWith("{")) {
            incoming = new JSONArray().put(new JSONObject(trimmed));
        } else {
            throw new IllegalArgumentException("JSON 格式不正确，需为书源对象或数组");
        }

        JSONArray existing = new JSONArray(prefs.getString("legado_json", "[]"));
        HashSet<String> seen = new HashSet<>();
        for (int i = 0; i < existing.length(); i++) {
            JSONObject o = existing.optJSONObject(i);
            if (o != null) seen.add(o.optString("bookSourceUrl") + "|" + o.optString("bookSourceName"));
        }

        int added = 0;
        for (int i = 0; i < incoming.length(); i++) {
            JSONObject o = incoming.optJSONObject(i);
            if (o == null) continue;
            String url = o.optString("bookSourceUrl", "");
            String name = o.optString("bookSourceName", "");
            if (url.isEmpty() && name.isEmpty()) continue;
            String key = url + "|" + name;
            if (seen.add(key)) {
                existing.put(o);
                added++;
            }
        }
        prefs.edit().putString("legado_json", existing.toString()).apply();
        return added;
    }

    int importLegadoFromFile(File f) throws Exception {
        try (FileInputStream in = new FileInputStream(f);
             ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) != -1) bos.write(buf, 0, n);
            return importLegadoJsonString(bos.toString("UTF-8"));
        }
    }

    int importLegadoFromUrl(String urlStr) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
        conn.setConnectTimeout(15000);
        conn.setReadTimeout(20000);
        conn.setRequestProperty("User-Agent", "Mozilla/5.0");
        int code = conn.getResponseCode();
        if (code < 200 || code >= 300) throw new IOException("订阅请求失败 HTTP " + code);
        try (InputStream in = conn.getInputStream();
             ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) != -1) bos.write(buf, 0, n);
            return importLegadoJsonString(bos.toString("UTF-8"));
        }
    }

    void deleteLegado(String id) {
        try {
            JSONArray oldArr = new JSONArray(prefs.getString("legado_json", "[]"));
            JSONArray newArr = new JSONArray();
            for (int i = 0; i < oldArr.length(); i++) {
                JSONObject o = oldArr.optJSONObject(i);
                if (o == null) continue;
                String url = o.optString("bookSourceUrl", "");
                String name = o.optString("bookSourceName", url);
                String oid = "legado_" + Math.abs((url + name).hashCode());
                if (id.equals(oid)) continue;
                newArr.put(o);
            }
            prefs.edit().putString("legado_json", newArr.toString()).apply();
        } catch (Throwable ignored) {}
    }

    private String readAsset(String path) throws IOException {
        try (InputStream in = ctx.getAssets().open(path);
             ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) != -1) bos.write(buf, 0, n);
            return bos.toString(StandardCharsets.UTF_8.name());
        }
    }
}
