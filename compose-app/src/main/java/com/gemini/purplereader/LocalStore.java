package com.gemini.purplereader;

import android.content.Context;
import android.content.SharedPreferences;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;

/**
 * Local storage for bookshelf, reading history, bookmarks, cached chapter texts,
 * downloaded official audio files, and imported TXT books.
 */
public final class LocalStore {
    private static final String PREFS = "purple_reader_prefs";
    private final Context ctx;
    private final SharedPreferences prefs;

    LocalStore(Context ctx) {
        this.ctx = ctx.getApplicationContext();
        this.prefs = this.ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    // ---------- Bookshelf ----------

    List<Models.BookItem> shelf() {
        List<Models.BookItem> out = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(prefs.getString("shelf_json", "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                out.add(new Models.BookItem(
                    o.optString("src", Models.SRC_FQ_NOVEL),
                    o.optString("id", ""),
                    o.optString("title", "未命名"),
                    o.optString("sub", ""),
                    o.optBoolean("comic", false),
                    o.optString("cover", "")
                ));
            }
        } catch (Throwable ignored) {}
        return out;
    }

    boolean isOnShelf(Models.BookItem book) {
        for (Models.BookItem b : shelf()) {
            if (b.sourceId.equals(book.sourceId) && b.id.equals(book.id)) return true;
        }
        return false;
    }

    void toggleShelf(Models.BookItem book) {
        try {
            JSONArray oldArr = new JSONArray(prefs.getString("shelf_json", "[]"));
            JSONArray newArr = new JSONArray();
            boolean removed = false;
            for (int i = 0; i < oldArr.length(); i++) {
                JSONObject o = oldArr.optJSONObject(i);
                if (o == null) continue;
                if (book.sourceId.equals(o.optString("src")) && book.id.equals(o.optString("id"))) {
                    removed = true;
                    continue;
                }
                newArr.put(o);
            }
            if (!removed) {
                JSONObject item = new JSONObject();
                item.put("src", book.sourceId);
                item.put("id", book.id);
                item.put("title", book.title);
                item.put("sub", book.subtitle);
                item.put("comic", book.isComic);
                item.put("cover", book.coverUrl);
                JSONArray prepended = new JSONArray();
                prepended.put(item);
                for (int i = 0; i < newArr.length(); i++) prepended.put(newArr.get(i));
                newArr = prepended;
            }
            prefs.edit().putString("shelf_json", newArr.toString()).apply();
        } catch (Throwable ignored) {}
    }

    // ---------- Bookmarks ----------

    public static final class Bookmark {
        final String sourceId;
        final String bookId;
        final String bookTitle;
        final int chapterIdx;
        final String chapterTitle;
        final long time;

        Bookmark(String sourceId, String bookId, String bookTitle, int chapterIdx, String chapterTitle, long time) {
            this.sourceId = sourceId;
            this.bookId = bookId;
            this.bookTitle = bookTitle;
            this.chapterIdx = chapterIdx;
            this.chapterTitle = chapterTitle;
            this.time = time;
        }
    }

    List<Bookmark> bookmarks(Models.BookItem book) {
        List<Bookmark> out = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(prefs.getString("bm_json", "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                if (book != null && (!book.sourceId.equals(o.optString("src")) || !book.id.equals(o.optString("id")))) continue;
                out.add(new Bookmark(
                    o.optString("src"), o.optString("id"), o.optString("bt"),
                    o.optInt("idx"), o.optString("ct"), o.optLong("t")
                ));
            }
        } catch (Throwable ignored) {}
        return out;
    }

    void addBookmark(Models.BookItem book, int chapterIdx, String chapterTitle) {
        try {
            JSONArray oldArr = new JSONArray(prefs.getString("bm_json", "[]"));
            JSONArray newArr = new JSONArray();
            JSONObject cur = new JSONObject();
            cur.put("src", book.sourceId);
            cur.put("id", book.id);
            cur.put("bt", book.title);
            cur.put("idx", chapterIdx);
            cur.put("ct", chapterTitle);
            cur.put("t", System.currentTimeMillis());
            newArr.put(cur);
            for (int i = 0; i < oldArr.length() && newArr.length() < 100; i++) {
                JSONObject o = oldArr.optJSONObject(i);
                if (o == null) continue;
                if (book.sourceId.equals(o.optString("src")) && book.id.equals(o.optString("id")) && o.optInt("idx") == chapterIdx) continue;
                newArr.put(o);
            }
            prefs.edit().putString("bm_json", newArr.toString()).apply();
        } catch (Throwable ignored) {}
    }

    // ---------- Offline Chapter Cache ----------

    private File chapterFile(String sourceId, String bookId, String chapterId) {
        File dir = new File(ctx.getFilesDir(), "cache/" + safe(sourceId) + "_" + safe(bookId));
        if (!dir.exists()) dir.mkdirs();
        return new File(dir, safe(chapterId) + ".txt");
    }

    String readCachedChapter(String sourceId, String bookId, String chapterId) {
        File f = chapterFile(sourceId, bookId, chapterId);
        if (!f.exists()) return null;
        try (FileInputStream in = new FileInputStream(f);
             ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) != -1) bos.write(buf, 0, n);
            return bos.toString("UTF-8");
        } catch (Throwable e) {
            return null;
        }
    }

    void saveBookTitleForCache(String sourceId, String bookId, String title) {
        if (title == null || title.trim().isEmpty()) return;
        prefs.edit().putString("cname_" + safe(sourceId) + "_" + safe(bookId), title.trim()).apply();
    }

    void saveBookMetaForCache(Models.BookItem book) {
        if (book == null || book.id == null || book.id.trim().isEmpty()) return;
        try {
            String key = safe(book.sourceId) + "_" + safe(book.id);
            JSONObject o = new JSONObject();
            o.put("src", book.sourceId);
            o.put("id", book.id);
            o.put("title", book.title == null ? "" : book.title);
            o.put("comic", book.isComic);
            o.put("cover", book.coverUrl == null ? "" : book.coverUrl);
            SharedPreferences.Editor ed = prefs.edit().putString("cmeta_" + key, o.toString());
            if (book.title != null && !book.title.trim().isEmpty()) {
                ed.putString("cname_" + key, book.title.trim());
            }
            ed.apply();
        } catch (Throwable ignored) {}
    }

    Models.BookItem loadBookMetaForCache(String key) {
        if (key == null || key.isEmpty()) return null;
        try {
            String raw = prefs.getString("cmeta_" + key, null);
            if (raw == null || raw.isEmpty()) return null;
            JSONObject o = new JSONObject(raw);
            String id = o.optString("id", "");
            if (id.isEmpty()) return null;
            return new Models.BookItem(
                o.optString("src", Models.SRC_FQ_NOVEL),
                id,
                o.optString("title", cacheDisplayTitle(key)),
                "",
                o.optBoolean("comic", false),
                o.optString("cover", "")
            );
        } catch (Throwable ignored) {
            return null;
        }
    }

    String cacheDisplayTitle(String key) {
        return prefs.getString("cname_" + key, key);
    }

    void writeCachedChapter(String sourceId, String bookId, String chapterId, String text) {
        File f = chapterFile(sourceId, bookId, chapterId);
        try (FileOutputStream out = new FileOutputStream(f)) {
            out.write(text.getBytes(StandardCharsets.UTF_8));
        } catch (Throwable ignored) {}
    }

    boolean isChapterCached(String sourceId, String bookId, String chapterId) {
        return chapterFile(sourceId, bookId, chapterId).exists();
    }

    int cachedChapterCount(String sourceId, String bookId) {
        File dir = new File(ctx.getFilesDir(), "cache/" + safe(sourceId) + "_" + safe(bookId));
        String[] list = dir.list();
        return list == null ? 0 : list.length;
    }

    // ---------- Offline Comic Chapter Cache ----------

    File comicChapterDirReadOnly(String sourceId, String bookId, String chapterId) {
        return new File(ctx.getFilesDir(), "comic_cache/" + safe(sourceId) + "_" + safe(bookId) + "/" + safe(chapterId));
    }

    File comicChapterDir(String sourceId, String bookId, String chapterId) {
        File dir = comicChapterDirReadOnly(sourceId, bookId, chapterId);
        if (!dir.exists()) dir.mkdirs();
        return dir;
    }

    File comicPageFile(String sourceId, String bookId, String chapterId, int pageIndex) {
        return new File(comicChapterDirReadOnly(sourceId, bookId, chapterId), "p_" + pageIndex + ".img");
    }

    boolean hasValidComicPages(File chDir) {
        if (chDir == null || !chDir.isDirectory()) return false;
        File[] files = chDir.listFiles();
        if (files == null) return false;
        for (File f : files) {
            if (f.isFile() && f.length() > 512 && f.getName().startsWith("p_")) {
                return true;
            }
        }
        return false;
    }

    boolean isComicChapterCached(String sourceId, String bookId, String chapterId) {
        return hasValidComicPages(comicChapterDirReadOnly(sourceId, bookId, chapterId));
    }

    int cachedComicChapterCount(String sourceId, String bookId) {
        File dir = new File(ctx.getFilesDir(), "comic_cache/" + safe(sourceId) + "_" + safe(bookId));
        File[] subDirs = dir.listFiles();
        if (subDirs == null) return 0;
        int valid = 0;
        for (File sub : subDirs) {
            if (hasValidComicPages(sub)) {
                valid++;
            } else if (sub.isDirectory()) {
                deleteRecursive(sub);
            }
        }
        return valid;
    }

    long dirSizeBytes(File dir) {
        if (dir == null || !dir.exists()) return 0L;
        if (dir.isFile()) return dir.length();
        long sum = 0L;
        File[] files = dir.listFiles();
        if (files != null) {
            for (File f : files) sum += dirSizeBytes(f);
        }
        return sum;
    }

    void deleteRecursive(File f) {
        if (f == null || !f.exists()) return;
        if (f.isDirectory()) {
            File[] files = f.listFiles();
            if (files != null) {
                for (File c : files) deleteRecursive(c);
            }
        }
        f.delete();
    }

    public static final class CacheSummary {
        final String key;
        final File dir;
        final int count;
        final long bytes;
        final boolean isComic;

        CacheSummary(String key, File dir, int count, long bytes, boolean isComic) {
            this.key = key;
            this.dir = dir;
            this.count = count;
            this.bytes = bytes;
            this.isComic = isComic;
        }
    }

    List<CacheSummary> listAllCaches() {
        List<CacheSummary> out = new ArrayList<>();
        File nRoot = new File(ctx.getFilesDir(), "cache");
        File[] nDirs = nRoot.listFiles();
        if (nDirs != null) {
            for (File d : nDirs) {
                if (!d.isDirectory()) continue;
                String[] items = d.list();
                if (items == null || items.length == 0) continue;
                out.add(new CacheSummary(d.getName(), d, items.length, dirSizeBytes(d), false));
            }
        }
        File cRoot = new File(ctx.getFilesDir(), "comic_cache");
        File[] cDirs = cRoot.listFiles();
        if (cDirs != null) {
            for (File d : cDirs) {
                if (!d.isDirectory()) continue;
                File[] subs = d.listFiles();
                if (subs == null) continue;
                int validCount = 0;
                for (File sub : subs) {
                    if (hasValidComicPages(sub)) validCount++;
                }
                if (validCount == 0) continue;
                out.add(new CacheSummary(d.getName(), d, validCount, dirSizeBytes(d), true));
            }
        }
        return out;
    }

    // ---------- Downloaded Official Audio ----------

    File audioDir() {
        File base = ctx.getExternalFilesDir("audiobooks");
        if (base == null) base = new File(ctx.getFilesDir(), "audiobooks");
        if (!base.exists()) base.mkdirs();
        return base;
    }

    File audioFile(String bookId, String chapterId, String toneId, String ext) {
        File dir = new File(audioDir(), safe(bookId));
        if (!dir.exists()) dir.mkdirs();
        return new File(dir, safe(chapterId) + "_" + safe(toneId) + "." + safe(ext));
    }

    File findDownloadedAudio(String bookId, String chapterId) {
        File dir = new File(audioDir(), safe(bookId));
        if (!dir.isDirectory()) return null;
        String prefix = safe(chapterId) + "_";
        File[] files = dir.listFiles();
        if (files == null) return null;
        for (File f : files) {
            if (f.getName().startsWith(prefix) && f.length() > 1024) return f;
        }
        return null;
    }

    File findDownloadedAudioForTone(String bookId, String chapterId, String toneId) {
        File dir = new File(audioDir(), safe(bookId));
        if (!dir.isDirectory()) return null;
        String prefix = safe(chapterId) + "_" + safe(toneId) + ".";
        File[] files = dir.listFiles();
        if (files == null) return null;
        for (File f : files) {
            if (f.getName().startsWith(prefix) && f.length() > 1024) return f;
        }
        return null;
    }

    List<File> listAllDownloadedAudio() {
        List<File> out = new ArrayList<>();
        collectFiles(audioDir(), out);
        out.sort((a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        return out;
    }

    private void collectFiles(File dir, List<File> out) {
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File f : files) {
            if (f.isDirectory()) collectFiles(f, out);
            else if (f.length() > 512) out.add(f);
        }
    }

    // ---------- Local TXT Import (auto chapter split) ----------

    Models.BookItem importTxtFile(File file) throws Exception {
        String raw = readTextSmart(file);
        if (raw.trim().length() < 10) throw new IOException("文件内容为空或无法识别");
        String baseName = file.getName();
        int dot = baseName.lastIndexOf('.');
        if (dot > 0) baseName = baseName.substring(0, dot);
        String bookId = "txt_" + Math.abs(file.getAbsolutePath().hashCode());

        List<Models.ChapterItem> chList = new ArrayList<>();
        String[] lines = raw.split("\\r?\\n");
        java.util.regex.Pattern chapPat = java.util.regex.Pattern.compile(
            "^\\s*(第[零一二三四五六七八九十百千万0-9]+[章回节卷部篇集].{0,36}|Chapter\\s+\\d+.{0,36})\\s*$"
        );
        String curTitle = "开始阅读";
        StringBuilder curBody = new StringBuilder();
        int seq = 0;

        for (String line : lines) {
            String trimmed = line.trim();
            if (chapPat.matcher(trimmed).matches() && curBody.length() > 40) {
                seq++;
                String cid = "c_" + seq;
                chList.add(new Models.ChapterItem(cid, curTitle));
                writeCachedChapter("local", bookId, cid, curBody.toString());
                curTitle = trimmed;
                curBody.setLength(0);
            } else if (!trimmed.isEmpty()) {
                if (chapPat.matcher(trimmed).matches() && curBody.length() == 0 && seq == 0) {
                    curTitle = trimmed;
                } else {
                    if (curBody.length() > 0) curBody.append('\n');
                    curBody.append('　').append(trimmed);
                }
            }
        }
        if (curBody.length() > 0) {
            seq++;
            String cid = "c_" + seq;
            chList.add(new Models.ChapterItem(cid, curTitle));
            writeCachedChapter("local", bookId, cid, curBody.toString());
        }

        // Save catalog metadata
        JSONArray arr = new JSONArray();
        for (Models.ChapterItem c : chList) {
            JSONObject o = new JSONObject();
            o.put("id", c.id);
            o.put("t", c.title);
            arr.put(o);
        }
        prefs.edit().putString("local_toc_" + bookId, arr.toString()).apply();

        Models.BookItem item = new Models.BookItem("local", bookId, baseName, "本地 TXT · 共 " + chList.size() + " 章", false);
        if (!isOnShelf(item)) toggleShelf(item);
        return item;
    }

    List<Models.ChapterItem> localCatalog(String bookId) {
        List<Models.ChapterItem> out = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(prefs.getString("local_toc_" + bookId, "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                out.add(new Models.ChapterItem(o.optString("id"), o.optString("t")));
            }
        } catch (Throwable ignored) {}
        return out;
    }

    private static String readTextSmart(File f) throws IOException {
        byte[] data;
        try (FileInputStream in = new FileInputStream(f);
             ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) != -1) bos.write(buf, 0, n);
            data = bos.toByteArray();
        }
        if (data.length >= 3 && (data[0] & 0xFF) == 0xEF && (data[1] & 0xFF) == 0xBB && (data[2] & 0xFF) == 0xBF) {
            return new String(data, 3, data.length - 3, StandardCharsets.UTF_8);
        }
        String utf8 = new String(data, StandardCharsets.UTF_8);
        if (!utf8.contains("\uFFFD")) return utf8;
        try {
            return new String(data, "GB18030");
        } catch (Throwable e) {
            return utf8;
        }
    }

    static String safe(String s) {
        if (s == null) return "x";
        return s.replaceAll("[^a-zA-Z0-9._-]", "_");
    }
}
