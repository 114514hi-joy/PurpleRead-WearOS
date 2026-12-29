package com.gemini.purplereader;

import android.content.Context;
import android.text.Html;
import com.lowh202.h2rebuild.FqCore;
import java.io.IOException;
import java.net.URLEncoder;
import java.util.*;
import java.util.regex.*;
import org.json.*;

public final class SourceClient {
    private static final Pattern ID_PAT = Pattern.compile("[0-9]{6,21}");
    private static final Pattern ARTICLE_PAT = Pattern.compile("(?is)<article\\b[^>]*>(.*?)</article>");

    private static String checkId(String s) throws IOException {
        if (s == null || !ID_PAT.matcher(s).matches()) {
            throw new IOException("无效 ID");
        }
        return s;
    }

    private static String clean(String raw) {
        if (raw == null) return "";
        String s = Html.fromHtml(raw, Html.FROM_HTML_MODE_LEGACY).toString();
        return s.replace('\u00a0', ' ').trim();
    }

    private static boolean restricted(JSONObject o) {
        if (o == null) return false;
        String[] keys = {"needPay", "need_pay", "isChapterLock", "is_chapter_lock", "vip_book"};
        for (String k : keys) {
            if (o.has(k)) {
                String v = o.optString(k, "0");
                if (!"0".equals(v) && !"false".equalsIgnoreCase(v)) {
                    return true;
                }
            }
        }
        return false;
    }

    static Models.SearchResult search(Context ctx, Models.SourceItem src, String query, int offset) throws Exception {
        if (src.id.startsWith("legado_")) {
            BookSourceManager.ManagedSource ms = new BookSourceManager(ctx).findById(src.id);
            if (ms == null) throw new IllegalStateException("未找到该 Legado 书源");
            return LegadoEngine.search(ms, query, (offset / 10) + 1);
        }
        if (src.id.startsWith("myacg_")) {
            BookSourceManager.ManagedSource ms = new BookSourceManager(ctx).findById(src.id);
            if (ms == null) throw new IllegalStateException("未找到该 MyACG 书源");
            return JsSourceEngine.searchMyAcg(ctx, ms, query);
        }
        if (src.id.startsWith("venera_")) {
            BookSourceManager.ManagedSource ms = new BookSourceManager(ctx).findById(src.id);
            if (ms == null) throw new IllegalStateException("未找到该 Venera 书源");
            return JsSourceEngine.probeVenera(ctx, ms, query);
        }
        Models.SearchResult res = new Models.SearchResult();
        if (Models.SRC_CLASSIC.equals(src.id)) {
            String q = query == null ? "" : query.trim();
            for (Models.BookItem b : Models.classicBooks()) {
                if (q.isEmpty() || b.title.contains(q) || b.subtitle.contains(q)) {
                    res.items.add(b);
                }
            }
            return res;
        }

        if (src.isComic) {
            // Try explicit comic tab_type=8 first, then global search (strict comic tab matching), then tab_type=11
            String[] attempts = {
                "search?query=" + URLEncoder.encode(query, "UTF-8") + "&tab_type=8&offset=" + offset + "&count=10",
                "search?query=" + URLEncoder.encode(query, "UTF-8") + "&offset=" + offset + "&count=10",
                "search?query=" + URLEncoder.encode(query, "UTF-8") + "&tab_type=11&offset=" + offset + "&count=10"
            };
            Exception lastErr = null;
            for (String path : attempts) {
                try {
                    JSONObject root = FqCore.get(ctx, path);
                    JSONArray tabs = root.optJSONArray("search_tabs");
                    if (tabs == null) continue;
                    StringBuilder logTabs = new StringBuilder();
                    for (int k = 0; k < tabs.length(); k++) {
                        JSONObject t = tabs.optJSONObject(k);
                        if (t != null) {
                            logTabs.append("[").append(t.optInt("tab_type", -1)).append(":").append(t.optString("title", "")).append("] ");
                        }
                    }
                    android.util.Log.i("PurpleRead", "comic search tabs for " + path + " -> " + logTabs);
                    parseSearchTabs(tabs, src, query, offset, res, true);
                    if (!res.items.isEmpty()) return res;
                } catch (Exception e) {
                    lastErr = e;
                    android.util.Log.w("PurpleRead", "comic search failed: " + path + " -> " + e.getMessage());
                }
            }
            if (res.items.isEmpty() && lastErr != null) throw lastErr;
            return res;
        }

        // Novel search (tab_type=3)
        String path = "search?query=" + URLEncoder.encode(query, "UTF-8")
            + "&tab_type=3&offset=" + offset + "&count=10";
        JSONObject root = FqCore.get(ctx, path);
        JSONArray tabs = root.optJSONArray("search_tabs");
        if (tabs != null) {
            parseSearchTabs(tabs, src, query, offset, res, true);
        }
        return res;
    }

    private static void parseSearchTabs(JSONArray tabs, Models.SourceItem src, String query, int offset,
                                        Models.SearchResult res, boolean strictTab) {
        HashSet<String> seen = new HashSet<>();
        for (int k = 0; k < tabs.length(); k++) {
            JSONObject tab = tabs.optJSONObject(k);
            if (tab == null) continue;
            int tt = tab.optInt("tab_type", -1);
            String title = tab.optString("title", "");
            if (strictTab) {
                boolean match = src.isComic
                    ? (title.contains("漫") || tt == 8 || tt == 11 || tt == 13)
                    : (tt == 3);
                if (!match) continue;
            }

            JSONArray list = tab.optJSONArray("data");
            if (list == null) continue;
            for (int i = 0; i < list.length() && res.items.size() < 25; i++) {
                JSONObject row = list.optJSONObject(i);
                if (row == null) continue;
                JSONArray data = row.optJSONArray("book_data");
                if (data != null && data.length() > 0) {
                    for (int j = 0; j < data.length() && res.items.size() < 25; j++) {
                        addBookCandidate(data.optJSONObject(j), src, query, title, seen, res);
                    }
                } else {
                    addBookCandidate(row, src, query, title, seen, res);
                }
            }
            if (tab.optBoolean("has_more") && tab.optInt("next_offset", -1) > offset) {
                res.nextOffset = tab.optInt("next_offset");
            }
            if (!res.items.isEmpty()) break;
        }
    }

    private static void addBookCandidate(JSONObject b, Models.SourceItem src, String query, String tabTitle,
                                         HashSet<String> seen, Models.SearchResult res) {
        if (b == null) return;
        String id = b.optString("book_id", "");
        if (id.isEmpty()) id = b.optString("id", "");
        String name = clean(b.optString("book_name", ""));
        if (name.isEmpty()) name = clean(b.optString("title", ""));
        if (name.isEmpty() || !ID_PAT.matcher(id).matches() || !seen.add(id)) return;
        String orig = clean(b.optString("original_book_name", ""));
        String author = clean(b.optString("author", ""));
        String sub = author.isEmpty() ? (tabTitle.isEmpty() ? (src.isComic ? "漫画" : "") : tabTitle) : author;
        if (!orig.isEmpty() && !orig.equals(name)) {
            if (orig.contains(query) || query.contains(orig)) {
                String tmp = name;
                name = orig;
                orig = tmp;
            }
            sub = sub.isEmpty() ? ("又名：" + orig) : (sub + "\n又名：" + orig);
        }
        String cover = b.optString("thumb_url", "");
        if (cover.isEmpty()) cover = b.optString("cover_url", "");
        if (cover.isEmpty()) cover = b.optString("cover", "");
        if (cover.isEmpty()) cover = b.optString("book_cover", "");
        if (!isHttpUrl(cover)) cover = "";
        res.items.add(new Models.BookItem(src.id, id, name, sub, src.isComic, cover));
    }

    static Models.SearchResult homepageRecommend(Context ctx, boolean isComic, int offset) throws Exception {
        Models.SearchResult res = new Models.SearchResult();
        String srcId = isComic ? Models.SRC_FQ_MANGA : Models.SRC_FQ_NOVEL;
        String[] paths = isComic
            ? new String[]{
                "recommend/homepage?tab_type=8&offset=" + offset,
                "recommend/homepage?tab_type=24&offset=" + offset
              }
            : new String[]{
                "recommend/homepage?tab_type=2&offset=" + offset,
                "recommend/homepage?tab_type=1&offset=" + offset
              };
        HashSet<String> seen = new HashSet<>();
        Exception lastErr = null;
        for (String p : paths) {
            try {
                JSONObject root = FqCore.get(ctx, p, 22000);
                collectRecommendBooks(root.opt("data"), srcId, isComic, seen, res);
                if (res.items.isEmpty()) {
                    collectRecommendBooks(root, srcId, isComic, seen, res);
                }
                if (!res.items.isEmpty()) {
                    res.nextOffset = offset + 10;
                    android.util.Log.i("PurpleRead", "recommend OK: " + p + " -> " + res.items.size());
                    return res;
                }
            } catch (Exception e) {
                lastErr = e;
                android.util.Log.w("PurpleRead", "recommend failed: " + p + " -> " + e.getMessage());
            }
        }
        // Fallback strictly within the matching media type (never mix novels into comics!)
        if (res.items.isEmpty()) {
            Models.SourceItem fallbackSrc = new Models.SourceItem(srcId, isComic ? "番茄漫画" : "番茄小说", "", isComic);
            String[] kws = isComic ? new String[]{"漫画", "热血"} : new String[]{"玄幻"};
            for (String kw : kws) {
                try {
                    Models.SearchResult sr = search(ctx, fallbackSrc, kw, offset);
                    if (!sr.items.isEmpty()) return sr;
                } catch (Exception e) {
                    lastErr = e;
                }
            }
            if (lastErr != null) throw lastErr;
        }
        return res;
    }

    private static void collectRecommendBooks(Object node, String srcId, boolean isComic,
                                              HashSet<String> seen, Models.SearchResult res) {
        if (node == null || res.items.size() >= 25) return;
        if (node instanceof JSONObject) {
            JSONObject o = (JSONObject) node;
            String id = o.optString("book_id", "");
            String name = clean(o.optString("book_name", ""));
            if (!name.isEmpty() && ID_PAT.matcher(id).matches() && seen.add(id)) {
                if (isComic) {
                    int bt = o.optInt("book_type", -1);
                    String mt = o.optString("media_type", "");
                    if (bt == 0 || "novel".equalsIgnoreCase(mt)) {
                        return;
                    }
                }
                String author = clean(o.optString("author", ""));
                String cat = clean(o.optString("category", ""));
                String score = o.optString("score", "");
                String sub = author;
                if (!cat.isEmpty()) sub = sub.isEmpty() ? cat : (sub + " · " + cat);
                if (!score.isEmpty() && !"0".equals(score) && !"0.0".equals(score)) {
                    sub = sub.isEmpty() ? (score + "分") : (sub + " · " + score + "分");
                }
                String cover = o.optString("thumb_url", "");
                if (cover.isEmpty()) cover = o.optString("cover_url", "");
                if (cover.isEmpty()) cover = o.optString("cover", "");
                if (cover.isEmpty()) cover = o.optString("book_cover", "");
                if (!isHttpUrl(cover)) cover = "";
                res.items.add(new Models.BookItem(srcId, id, name, sub, isComic, cover));
                return;
            }
            Iterator<String> keys = o.keys();
            while (keys.hasNext() && res.items.size() < 25) {
                collectRecommendBooks(o.opt(keys.next()), srcId, isComic, seen, res);
            }
        } else if (node instanceof JSONArray) {
            JSONArray arr = (JSONArray) node;
            for (int i = 0; i < arr.length() && res.items.size() < 25; i++) {
                collectRecommendBooks(arr.opt(i), srcId, isComic, seen, res);
            }
        }
    }

    static String bookIntro(Context ctx, Models.BookItem book) {
        return bookMeta(ctx, book)[0];
    }

    static String[] bookMeta(Context ctx, Models.BookItem book) {
        String fallbackIntro = book.subtitle.isEmpty() ? "暂无简介，可直接点击开始阅读或加入书架。" : book.subtitle;
        String fallbackCover = book.coverUrl == null ? "" : book.coverUrl;
        if (Models.SRC_CLASSIC.equals(book.sourceId)) {
            return new String[]{"经典文学公版节选，支持离线直读、书签与语音朗读。", fallbackCover};
        }
        if ("local".equals(book.sourceId)) {
            return new String[]{"从本机 TXT 文件自动识别分章导入的离线书籍。", fallbackCover};
        }
        if (book.sourceId != null && book.sourceId.startsWith("myacg_")) {
            String[] cached = JsSourceEngine.cachedMetaMyAcg(book);
            if (cached != null) {
                String intro = (cached[0] == null || cached[0].isEmpty()) ? fallbackIntro : cached[0];
                String cover = (cached[1] == null || cached[1].isEmpty()) ? fallbackCover : cached[1];
                return new String[]{intro, cover};
            }
            return new String[]{fallbackIntro, fallbackCover};
        }
        try {
            JSONObject root = FqCore.get(ctx, "books/" + checkId(book.id) + "/detail");
            JSONObject d = root.optJSONObject("data");
            if (d == null) d = root;
            JSONObject info = d.optJSONObject("book_info");
            String cover = extractCover(d);
            if (cover.isEmpty() && info != null) cover = extractCover(info);
            if (cover.isEmpty()) cover = fallbackCover;

            JSONObject meta = info != null ? info : d;
            String abs = clean(d.optString("abstract", ""));
            if (abs.isEmpty()) abs = clean(meta.optString("abstract", ""));
            if (abs.isEmpty()) abs = clean(d.optString("description", ""));
            if (abs.isEmpty()) abs = clean(meta.optString("description", ""));
            if (abs.isEmpty()) abs = clean(d.optString("intro", ""));
            String cat = clean(d.optString("category", ""));
            if (cat.isEmpty()) cat = clean(meta.optString("category", ""));
            String score = d.optString("score", "");
            if (score.isEmpty()) score = meta.optString("score", "");
            StringBuilder sb = new StringBuilder();
            if (!cat.isEmpty()) sb.append("分类：").append(cat);
            if (!score.isEmpty() && !"0".equals(score)) {
                if (sb.length() > 0) sb.append(" · ");
                sb.append("评分：").append(score);
            }
            if (!abs.isEmpty()) {
                if (sb.length() > 0) sb.append("\n\n");
                sb.append(abs.length() > 260 ? abs.substring(0, 260) + "…" : abs);
            }
            return new String[]{sb.length() > 0 ? sb.toString() : fallbackIntro, cover};
        } catch (Throwable ignored) {}
        return new String[]{fallbackIntro, fallbackCover};
    }

    private static String extractCover(JSONObject o) {
        String[] keys = {"thumb_url", "detail_page_thumb_url", "expand_thumb_url", "cover_url", "cover", "book_cover"};
        for (String k : keys) {
            String u = o.optString(k, "");
            if (isHttpUrl(u)) return u;
        }
        return "";
    }

    static List<Models.ChapterItem> catalog(Context ctx, Models.BookItem book) throws Exception {
        if (book.sourceId.startsWith("myacg_")) {
            BookSourceManager.ManagedSource ms = new BookSourceManager(ctx).findById(book.sourceId);
            if (ms == null) throw new IllegalStateException("未找到该 MyACG 书源");
            return JsSourceEngine.detailMyAcg(ctx, ms, book);
        }
        if (book.sourceId.startsWith("legado_")) {
            BookSourceManager.ManagedSource ms = new BookSourceManager(ctx).findById(book.sourceId);
            if (ms == null) throw new IllegalStateException("未找到该 Legado 书源");
            return LegadoEngine.catalog(ms, book);
        }
        if (Models.SRC_CLASSIC.equals(book.sourceId)) {
            return Models.classicCatalog(book.id);
        }
        JSONObject data = FqCore.get(ctx, "books/" + checkId(book.id) + "/directory").getJSONObject("data");
        JSONArray items = data.getJSONArray("item_data_list");
        List<Models.ChapterItem> out = new ArrayList<>(items.length());
        for (int i = 0; i < items.length(); i++) {
            JSONObject e = items.getJSONObject(i);
            String id = checkId(e.getString("item_id"));
            String name = clean(e.optString("title", ""));
            out.add(new Models.ChapterItem(id, name.isEmpty() ? ("第 " + (i + 1) + (book.isComic ? " 话" : " 章")) : name));
        }
        return out;
    }

    static String novelContent(Context ctx, Models.BookItem book, Models.ChapterItem chapter) throws Exception {
        if (book.sourceId.startsWith("myacg_")) {
            BookSourceManager.ManagedSource ms = new BookSourceManager(ctx).findById(book.sourceId);
            if (ms == null) throw new IllegalStateException("未找到该 MyACG 书源");
            return JsSourceEngine.contentMyAcg(ctx, ms, chapter);
        }
        if (book.sourceId.startsWith("legado_")) {
            BookSourceManager.ManagedSource ms = new BookSourceManager(ctx).findById(book.sourceId);
            if (ms == null) throw new IllegalStateException("未找到该 Legado 书源");
            return LegadoEngine.content(ms, chapter);
        }
        if (Models.SRC_CLASSIC.equals(book.sourceId)) {
            return Models.classicContent(chapter.id);
        }
        JSONObject d = FqCore.get(ctx, "chapters/" + checkId(chapter.id) + "/novel").getJSONObject("data");
        JSONObject meta = d.optJSONObject("novel_data");
        if (meta == null || restricted(d) || restricted(meta)
            || !"0".equals(meta.optString("need_pay", "0"))
            || !d.optBoolean("content_decrypted", false)) {
            throw new IllegalStateException("提示：未提供免费正文或需要阅读权限，请返回目录。");
        }
        String html = d.optString("content", "");
        if (html.length() > 600000) throw new IOException("章节内容过大");
        Matcher article = ARTICLE_PAT.matcher(html);
        if (article.find()) {
            html = article.group(1);
        }
        html = html.replaceAll("(?is)<(header|footer|script|style|title)\\b[^>]*>.*?</\\1>", "")
            .replaceAll("(?i)</?(?:p|br|div|h[1-6])\\b[^>]*>", "\n")
            .replaceAll("<[^>]*>", "");
        StringBuilder out = new StringBuilder();
        for (String raw : html.split("[\\r\\n]+")) {
            String line = clean(raw).trim();
            if (line.isEmpty() || (out.length() == 0 && line.equals(chapter.title))) continue;
            if (out.length() > 0) out.append('\n');
            out.append('　').append(line);
        }
        if (out.length() < 3) {
            throw new IllegalStateException("提示：这一章没有可读正文。");
        }
        return out.toString();
    }

    static List<Models.ComicPage> comicPages(Context ctx, Models.BookItem book, Models.ChapterItem chapter) throws Exception {
        if (book.sourceId.startsWith("myacg_")) {
            BookSourceManager.ManagedSource ms = new BookSourceManager(ctx).findById(book.sourceId);
            if (ms == null) throw new IllegalStateException("未找到该 MyACG 漫画书源");
            return JsSourceEngine.comicPagesMyAcg(ctx, ms, chapter);
        }
        String path = "manga/" + checkId(chapter.id) + "?book_id=" + checkId(book.id);
        JSONObject root = FqCore.get(ctx, path, 60000);
        android.util.Log.i("PurpleRead", "manga payload keys: " + root.toString().substring(0, Math.min(200, root.toString().length())));
        List<Models.ComicPage> pages = new ArrayList<>();
        collectImages(root.opt("data"), pages);
        if (pages.isEmpty()) {
            collectImages(root, pages);
        }
        if (pages.isEmpty()) {
            throw new IllegalStateException("提示：本话未返回可显示的漫画图片。");
        }
        return pages;
    }

    private static void collectImages(Object node, List<Models.ComicPage> out) {
        if (node == null || out.size() > 150) return;
        if (node instanceof JSONObject) {
            JSONObject obj = (JSONObject) node;
            String[] keys = {"images", "pic_list", "pages", "img_list", "image_list", "chapter_images", "content"};
            for (String k : keys) {
                Object v = obj.opt(k);
                if (v instanceof JSONArray) {
                    collectImages(v, out);
                    if (!out.isEmpty()) return;
                }
            }
            String url = obj.optString("url", "");
            if (url.isEmpty()) url = obj.optString("image_url", "");
            if (url.isEmpty()) url = obj.optString("src", "");
            if (isHttpUrl(url)) {
                out.add(new Models.ComicPage(url, obj.optInt("width", 0), obj.optInt("height", 0)));
            }
        } else if (node instanceof JSONArray) {
            JSONArray arr = (JSONArray) node;
            for (int i = 0; i < arr.length(); i++) {
                Object el = arr.opt(i);
                if (el instanceof String) {
                    String s = ((String) el).trim();
                    if (isHttpUrl(s)) out.add(new Models.ComicPage(s, 0, 0));
                } else {
                    collectImages(el, out);
                }
            }
        }
    }

    private static boolean isHttpUrl(String s) {
        return s != null && (s.startsWith("https://") || s.startsWith("http://"));
    }
}
