package com.gemini.purplereader;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.Looper;
import com.lowh202.h2rebuild.FqCore;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.*;
import org.json.*;

/**
 * Fanqie official read-aloud audio resolver, streamer (MediaPlayer), and offline downloader.
 * Matches ch6vip/novel-sound's published API contract:
 *   - GET /api/v1/books/{bookId}/tones
 *   - GET /api/v1/audio/books/{bookId}/chapters/{itemId}?tone_id={toneId}
 */
public final class AudioEngine {
    public static final class VoiceTone {
        final String id;
        final String name;
        final String tag;

        VoiceTone(String id, String name, String tag) {
            this.id = id;
            this.name = name;
            this.tag = tag;
        }
    }

    public static final class AudioTrack {
        final String url;
        final String toneId;
        final String mimeOrExt;
        final String encryptionKey;
        final boolean isEncrypt;

        AudioTrack(String url, String toneId, String mimeOrExt, String encryptionKey, boolean isEncrypt) {
            this.url = url;
            this.toneId = toneId;
            this.mimeOrExt = mimeOrExt;
            this.encryptionKey = encryptionKey == null ? "" : encryptionKey;
            this.isEncrypt = isEncrypt;
        }
    }

    interface Listener {
        void onAudioState(boolean playing, String status, int posMs, int durMs);
        void onTrackEnded();
    }

    private final Context ctx;
    private final Handler main = new Handler(Looper.getMainLooper());
    private MediaPlayer mp;
    private Listener listener;
    private boolean prepared;
    private boolean playing;
    private float speed = 1.0f;
    private String currentStatus = "未播放";
    private final Runnable ticker = new Ticker();

    AudioEngine(Context ctx, Listener listener) {
        this.ctx = ctx.getApplicationContext();
        this.listener = listener;
    }

    boolean isPlaying() {
        return playing;
    }

    boolean isPaused() {
        return mp != null && prepared && !playing;
    }

    float getSpeed() {
        return speed;
    }

    String getStatus() {
        return currentStatus;
    }

    void setSpeed(float rate) {
        speed = rate;
        if (mp != null && prepared) {
            try {
                if (android.os.Build.VERSION.SDK_INT >= 23) {
                    boolean wasPlaying = playing;
                    mp.setPlaybackParams(mp.getPlaybackParams().setSpeed(speed));
                    if (!wasPlaying) mp.pause();
                }
            } catch (Throwable e) {
                android.util.Log.w("PurpleRead", "setSpeed failed rate=" + rate + ": " + e.getMessage());
            }
        }
        emit("语速 " + speed + "x");
    }

    void playSource(String urlOrPath, boolean isLocalFile) {
        stop();
        prepared = false;
        currentStatus = isLocalFile ? "正在打开离线音频…" : "正在缓冲番茄官方朗读…";
        emit(currentStatus);
        try {
            mp = new MediaPlayer();
            try {
                mp.setWakeMode(ctx, android.os.PowerManager.PARTIAL_WAKE_LOCK);
            } catch (Throwable ignored) {}
            mp.setAudioAttributes(new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build());
            if (!isLocalFile && (urlOrPath.startsWith("http://") || urlOrPath.startsWith("https://"))) {
                Map<String, String> headers = new HashMap<>();
                headers.put("User-Agent", "Mozilla/5.0 (Linux; Android 11) AppleWebKit/537.36 Chrome/122.0 Mobile Safari/537.36");
                mp.setDataSource(ctx, android.net.Uri.parse(urlOrPath), headers);
            } else {
                File f = new File(urlOrPath);
                try (FileInputStream fis = new FileInputStream(f)) {
                    mp.setDataSource(fis.getFD());
                }
            }
            mp.setOnPreparedListener(player -> {
                prepared = true;
                try {
                    if (android.os.Build.VERSION.SDK_INT >= 23 && Math.abs(speed - 1.0f) > 0.01f) {
                        player.setPlaybackParams(player.getPlaybackParams().setSpeed(speed));
                    }
                    player.start();
                    playing = true;
                    currentStatus = isLocalFile ? "离线音频播放中" : "番茄官方朗读中";
                    emit(currentStatus);
                    main.removeCallbacks(ticker);
                    main.postDelayed(ticker, 500);
                } catch (Throwable e) {
                    playing = false;
                    emit("播放启动失败");
                }
            });
            mp.setOnCompletionListener(player -> {
                playing = false;
                main.removeCallbacks(ticker);
                emit("本集播放完成");
                if (listener != null) listener.onTrackEnded();
            });
            mp.setOnErrorListener((player, what, extra) -> {
                prepared = false;
                playing = false;
                main.removeCallbacks(ticker);
                android.util.Log.w("PurpleRead", "MediaPlayer error what=" + what + " extra=" + extra + " url=" + urlOrPath);
                emit("音频加载失败 (" + what + "," + extra + ")");
                return true;
            });
            mp.prepareAsync();
        } catch (Throwable e) {
            prepared = false;
            playing = false;
            emit("音频初始化失败：" + (e.getMessage() == null ? "未知错误" : e.getMessage()));
        }
    }

    void togglePause() {
        if (mp == null || !prepared) return;
        try {
            if (mp.isPlaying()) {
                mp.pause();
                playing = false;
                main.removeCallbacks(ticker);
                emit("已暂停");
            } else {
                mp.start();
                playing = true;
                emit("播放中");
                main.removeCallbacks(ticker);
                main.postDelayed(ticker, 500);
            }
        } catch (Throwable ignored) {}
    }

    void seekTo(int ms) {
        if (mp == null || !prepared) return;
        try {
            mp.seekTo(Math.max(0, ms));
        } catch (Throwable ignored) {}
    }

    void stop() {
        prepared = false;
        playing = false;
        main.removeCallbacks(ticker);
        if (mp != null) {
            try {
                mp.stop();
            } catch (Throwable ignored) {}
            try {
                mp.release();
            } catch (Throwable ignored) {}
            mp = null;
        }
    }

    private void emit(String status) {
        currentStatus = status;
        if (listener == null) return;
        int pos = 0, dur = 0;
        if (mp != null && prepared) {
            try {
                pos = mp.getCurrentPosition();
                dur = mp.getDuration();
            } catch (Throwable ignored) {}
        }
        listener.onAudioState(playing, status, pos, dur);
    }

    private final class Ticker implements Runnable {
        @Override
        public void run() {
            if (!playing || mp == null) return;
            emit(currentStatus);
            main.postDelayed(this, 600);
        }
    }

    // ---------- Official Fanqie Audio API ----------

    static List<VoiceTone> fetchTones(Context ctx, String bookId) {
        List<VoiceTone> human = new ArrayList<>();
        List<VoiceTone> tts = new ArrayList<>();
        HashSet<String> seen = new HashSet<>();
        try {
            JSONObject root = FqCore.get(ctx, "books/" + bookId + "/tones");
            String rawTones = root.toString();
            android.util.Log.i("PurpleRead", "tones raw (" + rawTones.length() + "): " + rawTones.substring(0, Math.min(800, rawTones.length())));
            JSONObject data = root.optJSONObject("data");
            if (data == null) data = root;
            // Parse separated human/AI groups just like novel-sound's AudioToneSet
            collectGroup(data.opt("human_tones"), "真人讲书", seen, human);
            collectGroup(data.opt("audio_tones"), "真人讲书", seen, human);
            collectGroup(data.opt("tts_tones"), "智能朗读", seen, tts);
            collectGroup(data.opt("tone_list"), "智能朗读", seen, tts);
            collectGroup(data.opt("tones"), "智能朗读", seen, tts);
            if (human.isEmpty() && tts.isEmpty()) {
                collectTones(data, seen, tts);
            }
        } catch (Throwable e) {
            android.util.Log.w("PurpleRead", "fetchTones err: " + e.getMessage());
        }

        // Load previously recorded tone catalog (matching novel-sound AudioToneCatalog)
        android.content.SharedPreferences sp = ctx.getSharedPreferences("purple_reader_tones", Context.MODE_PRIVATE);
        try {
            if (!tts.isEmpty() || !human.isEmpty()) {
                JSONArray saved = new JSONArray();
                for (VoiceTone t : human) saved.put(new JSONObject().put("id", t.id).put("name", t.name).put("tag", t.tag));
                for (VoiceTone t : tts) saved.put(new JSONObject().put("id", t.id).put("name", t.name).put("tag", t.tag));
                sp.edit().putString("catalog_json", saved.toString()).apply();
            } else {
                JSONArray saved = new JSONArray(sp.getString("catalog_json", "[]"));
                for (int i = 0; i < saved.length(); i++) {
                    JSONObject o = saved.optJSONObject(i);
                    if (o == null) continue;
                    String id = o.optString("id", "");
                    if (!id.isEmpty() && seen.add(id)) {
                        String tag = o.optString("tag", "智能朗读");
                        VoiceTone vt = new VoiceTone(id, o.optString("name", "音色 " + id), tag);
                        if ("真人讲书".equals(tag)) human.add(vt);
                        else tts.add(vt);
                    }
                }
            }
        } catch (Throwable ignored) {}

        List<VoiceTone> out = new ArrayList<>();
        out.addAll(human);
        out.addAll(tts);
        if (out.isEmpty()) {
            out.add(new VoiceTone("0", "默认真人/官方", "真人讲书"));
            String[][] preset = {
                {"1", "温柔女声 · 智能", "智能朗读"},
                {"2", "磁性男声 · 智能", "智能朗读"},
                {"3", "清甜少女 · 智能", "智能朗读"},
                {"4", "沉稳播讲 · 智能", "智能朗读"},
                {"5", "活力少年 · 智能", "智能朗读"}
            };
            for (String[] p : preset) {
                if (seen.add(p[0])) out.add(new VoiceTone(p[0], p[1], p[2]));
            }
        }
        return out;
    }

    static String lookupCachedToneName(Context ctx, String toneId) {
        if (toneId == null || toneId.trim().isEmpty()) return "";
        String target = toneId.trim();
        try {
            android.content.SharedPreferences sp = ctx.getSharedPreferences("purple_reader_tones", Context.MODE_PRIVATE);
            JSONArray saved = new JSONArray(sp.getString("catalog_json", "[]"));
            for (int i = 0; i < saved.length(); i++) {
                JSONObject o = saved.optJSONObject(i);
                if (o == null) continue;
                if (target.equals(o.optString("id", "").trim())) {
                    return o.optString("name", "").trim();
                }
            }
        } catch (Throwable ignored) {}
        return "";
    }

    private static void collectGroup(Object node, String defaultTag, HashSet<String> seen, List<VoiceTone> out) {
        if (!(node instanceof JSONArray)) return;
        JSONArray arr = (JSONArray) node;
        for (int i = 0; i < arr.length() && out.size() < 32; i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            String id = o.optString("tone_id", o.optString("id", ""));
            String baseName = o.optString("tone_name", "").trim();
            if (baseName.isEmpty()) baseName = o.optString("name", "").trim();
            if (baseName.isEmpty()) baseName = o.optString("speaker_name", "").trim();
            String title = o.optString("title", "").trim();
            String name;
            if (!baseName.isEmpty() && !title.isEmpty() && !baseName.equals(title) && !baseName.contains(title)) {
                name = baseName + title;
            } else {
                name = !baseName.isEmpty() ? baseName : title;
            }
            boolean multi = o.optBoolean("is_multi_tone", false);
            if ("升级版".equals(name) && multi) {
                name = "多角色升级版";
            }
            String desc = o.optString("description", o.optString("sub_title", o.optString("desc", o.optString("badge", o.optString("tag", "")))));
            if (!id.isEmpty() && !name.isEmpty() && seen.add(id)) {
                String tag = defaultTag;
                if (multi) tag = defaultTag + " · 多角色";
                if (!desc.isEmpty() && !desc.equals(name)) tag = tag + " · " + desc;
                out.add(new VoiceTone(id, name, tag));
            }
        }
    }

    private static void collectTones(Object node, HashSet<String> seen, List<VoiceTone> out) {
        if (node == null || out.size() > 32) return;
        if (node instanceof JSONObject) {
            JSONObject o = (JSONObject) node;
            String id = o.optString("tone_id", "");
            if (id.isEmpty()) id = o.optString("id", "");
            String name = o.optString("name", "");
            if (name.isEmpty()) name = o.optString("tone_name", "");
            if (name.isEmpty()) name = o.optString("title", "");
            if (!id.isEmpty() && !name.isEmpty() && id.matches("[0-9]{1,8}") && seen.add(id)) {
                out.add(new VoiceTone(id, name, o.optString("tag", "智能朗读")));
                return;
            }
            Iterator<String> keys = o.keys();
            while (keys.hasNext()) {
                collectTones(o.opt(keys.next()), seen, out);
            }
        } else if (node instanceof JSONArray) {
            JSONArray arr = (JSONArray) node;
            for (int i = 0; i < arr.length(); i++) {
                collectTones(arr.opt(i), seen, out);
            }
        }
    }

    static AudioTrack fetchAudioTrack(Context ctx, String bookId, String itemId, String toneId) throws Exception {
        String tid = (toneId == null || toneId.trim().isEmpty()) ? "0" : toneId.trim();
        // Keep the requested tone FIRST; only fall back if upstream rejects with NO_THIS_TONE / empty.
        LinkedHashSet<String> candidateSet = new LinkedHashSet<>();
        candidateSet.add(tid);
        candidateSet.add("0");
        candidateSet.add("1");
        candidateSet.add("2");
        Exception lastErr = null;
        for (String tryTone : candidateSet) {
            try {
                String path = "audio/books/" + URLEncoder.encode(bookId, "UTF-8")
                    + "/chapters/" + URLEncoder.encode(itemId, "UTF-8")
                    + "?tone_id=" + URLEncoder.encode(tryTone, "UTF-8");
                JSONObject root = FqCore.get(ctx, path, 30000);
                JSONObject item0 = null;
                JSONArray dArr = root.optJSONArray("data");
                if (dArr != null && dArr.length() > 0) {
                    item0 = dArr.optJSONObject(0);
                } else {
                    item0 = root.optJSONObject("data");
                }
                String url = item0 != null ? item0.optString("main_url", "") : "";
                if (url.isEmpty() && item0 != null) url = item0.optString("backup_url", "");
                if (url.isEmpty()) url = findAudioUrl(root.opt("data"));
                if (url == null || url.isEmpty()) url = findAudioUrl(root);
                if (url != null && !url.isEmpty()) {
                    String encKey = item0 != null ? item0.optString("encryption_key", "") : "";
                    if (encKey.isEmpty() && item0 != null) encKey = item0.optString("spade_a", "");
                    boolean isEnc = item0 != null && item0.optBoolean("is_encrypt", !encKey.isEmpty());
                    String low = url.toLowerCase(Locale.US);
                    String ext = (low.contains("video_mp4") || low.contains(".mp4") || low.contains(".m4a")) ? "m4a"
                        : low.contains(".aac") ? "aac"
                        : low.contains(".wav") ? "wav" : "mp3";
                    android.util.Log.i("PurpleRead", "audio OK reqTone=" + tid + " gotTone=" + tryTone + " ext=" + ext + " enc=" + isEnc + " hasKey=" + !encKey.isEmpty());
                    return new AudioTrack(url, tryTone, ext, encKey, isEnc);
                }
            } catch (Exception e) {
                lastErr = e;
                android.util.Log.w("PurpleRead", "audio try tone=" + tryTone + " failed: " + e.getMessage());
            }
        }
        if (lastErr != null) throw lastErr;
        throw new IllegalStateException("提示：本章暂无可用的番茄官方朗读音频（可尝试切换音色或使用系统 TTS）。");
    }

    private static String findAudioUrl(Object node) {
        if (node == null) return null;
        if (node instanceof String) {
            String s = ((String) node).trim();
            if (isAudioUrl(s)) return s;
            return null;
        }
        if (node instanceof JSONObject) {
            JSONObject o = (JSONObject) node;
            String[] pref = {"main_url", "audio_url", "play_url", "url", "backup_url_1", "backup_url"};
            for (String k : pref) {
                Object v = o.opt(k);
                if (v instanceof String) {
                    String s = ((String) v).trim();
                    if (s.startsWith("http://") || s.startsWith("https://")) return s;
                }
            }
            Iterator<String> keys = o.keys();
            while (keys.hasNext()) {
                String k = keys.next();
                String hit = findAudioUrl(o.opt(k));
                if (hit != null) return hit;
            }
        } else if (node instanceof JSONArray) {
            JSONArray arr = (JSONArray) node;
            for (int i = 0; i < arr.length(); i++) {
                String hit = findAudioUrl(arr.opt(i));
                if (hit != null) return hit;
            }
        }
        return null;
    }

    private static boolean isAudioUrl(String s) {
        if (!(s.startsWith("https://") || s.startsWith("http://"))) return false;
        String low = s.toLowerCase(Locale.US);
        return low.contains(".mp3") || low.contains(".m4a") || low.contains(".aac")
            || low.contains(".wav") || low.contains("audio") || low.contains("tos-") || low.contains("play");
    }

    public interface DownloadHook {
        boolean isCancelled();
        void onBytes(int delta);
    }

    static File downloadAudio(String urlStr, File dest) throws Exception {
        return downloadAudio(urlStr, dest, null, false, null);
    }

    static File downloadAudio(String urlStr, File dest, String encryptionKey, boolean isEncrypt) throws Exception {
        return downloadAudio(urlStr, dest, encryptionKey, isEncrypt, null);
    }

    static File downloadAudio(String urlStr, File dest, String encryptionKey, boolean isEncrypt, DownloadHook hook) throws Exception {
        File tmp = new File(dest.getParentFile(), dest.getName() + ".part");
        HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
        conn.setConnectTimeout(15000);
        conn.setReadTimeout(30000);
        conn.setRequestProperty("User-Agent", "Mozilla/5.0");
        conn.setRequestProperty("Connection", "keep-alive");
        try {
            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) {
                throw new IOException("下载失败 HTTP " + code);
            }
            try (InputStream in = conn.getInputStream();
                 BufferedOutputStream out = new BufferedOutputStream(new FileOutputStream(tmp), 65536)) {
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) != -1) {
                    if (hook != null && hook.isCancelled()) {
                        tmp.delete();
                        throw new InterruptedIOException("cancelled");
                    }
                    out.write(buf, 0, n);
                    if (hook != null) hook.onBytes(n);
                }
            }
        } catch (Exception e) {
            if (hook != null && hook.isCancelled()) {
                tmp.delete();
            }
            throw e;
        } finally {
            conn.disconnect();
        }
        if (hook != null && hook.isCancelled()) {
            tmp.delete();
            throw new InterruptedIOException("cancelled");
        }
        if (tmp.length() < 512) {
            tmp.delete();
            throw new IOException("下载到的音频文件无效");
        }
        if (isEncrypt || CencDecryptor.isEncryptedMp4(tmp)) {
            byte[] key = CencDecryptor.decodeSpadeA(encryptionKey);
            if (key == null) {
                tmp.delete();
                throw new IOException("音频加密密钥解析失败");
            }
            long t0 = System.currentTimeMillis();
            boolean ok = CencDecryptor.decryptMp4InPlace(tmp, key);
            android.util.Log.i("PurpleRead", "CENC decrypt ok=" + ok + " ms=" + (System.currentTimeMillis() - t0) + " size=" + tmp.length());
            if (!ok) {
                tmp.delete();
                throw new IOException("音频解密失败");
            }
        }
        if (dest.exists()) dest.delete();
        if (!tmp.renameTo(dest)) {
            throw new IOException("保存音频文件失败");
        }
        return dest;
    }
}
