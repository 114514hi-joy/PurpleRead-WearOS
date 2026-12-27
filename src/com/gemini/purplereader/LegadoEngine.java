package com.gemini.purplereader;

import android.text.Html;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.*;
import java.util.regex.*;
import org.json.*;

/**
 * Lightweight pure-Java Legado JSON rule runner for search, catalog, and content.
 * Supports JSONPath-style rules ($.data.list[*].title), regex (##pat##rep), and HTML fallback.
 */
final class LegadoEngine {
    static Models.SearchResult search(BookSourceManager.ManagedSource src, String query, int page) throws Exception {
        Models.SearchResult res = new Models.SearchResult();
        JSONObject def = new JSONObject(src.rawJson);
        String searchUrl = def.optString("searchUrl", "");
        String baseUrl = def.optString("bookSourceUrl", "");
        if (searchUrl.isEmpty()) {
            throw new IllegalStateException("该 Legado 书源未配置 searchUrl");
        }
        String url = resolveUrl(baseUrl, searchUrl
            .replace("{{key}}", URLEncoder.encode(query, "UTF-8"))
            .replace("{{page}}", String.valueOf(Math.max(1, page))));
        if (url.contains(",{")) url = url.substring(0, url.indexOf(",{"));

        String body = httpGet(url, def.optString("header", ""));
        JSONObject rSearch = def.optJSONObject("ruleSearch");
        if (rSearch == null) throw new IllegalStateException("书源缺少 ruleSearch 规则");

        String listRule = rSearch.optString("bookList", "");
        String nameRule = rSearch.optString("name", "");
        String authorRule = rSearch.optString("author", "");
        String urlRule = rSearch.optString("bookUrl", "");

        if (body.trim().startsWith("{") || body.trim().startsWith("[")) {
            Object root = body.trim().startsWith("{") ? new JSONObject(body) : new JSONArray(body);
            List<Object> items = extractJsonList(root, listRule);
            for (Object it : items) {
                if (!(it instanceof JSONObject)) continue;
                JSONObject o = (JSONObject) it;
                String name = clean(extractJsonValue(o, nameRule));
                String bookUrl = resolveUrl(baseUrl, extractJsonValue(o, urlRule));
                if (name.isEmpty() || bookUrl.isEmpty()) continue;
                String author = clean(extractJsonValue(o, authorRule));
                res.items.add(new Models.BookItem(src.id, bookUrl, name, author, false));
                if (res.items.size() >= 25) break;
            }
        } else {
            // Simple HTML link fallback when rule returns HTML page
            Pattern aPat = Pattern.compile("(?is)<a[^>]+href=[\"']([^\"']+)[\"'][^>]*>(.*?)</a>");
            Matcher m = aPat.matcher(body);
            HashSet<String> seen = new HashSet<>();
            while (m.find() && res.items.size() < 20) {
                String href = resolveUrl(baseUrl, m.group(1));
                String text = clean(m.group(2));
                if (text.length() < 2 || text.length() > 40) continue;
                if (text.contains(query) && seen.add(href)) {
                    res.items.add(new Models.BookItem(src.id, href, text, src.name, false));
                }
            }
        }
        return res;
    }

    static List<Models.ChapterItem> catalog(BookSourceManager.ManagedSource src, Models.BookItem book) throws Exception {
        JSONObject def = new JSONObject(src.rawJson);
        String baseUrl = def.optString("bookSourceUrl", "");
        String body = httpGet(book.id, def.optString("header", ""));
        List<Models.ChapterItem> out = new ArrayList<>();
        JSONObject rToc = def.optJSONObject("ruleToc");

        if (rToc != null && (body.trim().startsWith("{") || body.trim().startsWith("["))) {
            Object root = body.trim().startsWith("{") ? new JSONObject(body) : new JSONArray(body);
            List<Object> list = extractJsonList(root, rToc.optString("chapterList", ""));
            String nRule = rToc.optString("chapterName", "");
            String uRule = rToc.optString("chapterUrl", "");
            for (Object it : list) {
                if (!(it instanceof JSONObject)) continue;
                JSONObject o = (JSONObject) it;
                String title = clean(extractJsonValue(o, nRule));
                String url = resolveUrl(baseUrl, extractJsonValue(o, uRule));
                if (!url.isEmpty()) {
                    out.add(new Models.ChapterItem(url, title.isEmpty() ? "第 " + (out.size() + 1) + " 章" : title));
                }
            }
        } else {
            Pattern aPat = Pattern.compile("(?is)<a[^>]+href=[\"']([^\"']+)[\"'][^>]*>(.*?)</a>");
            Matcher m = aPat.matcher(body);
            while (m.find() && out.size() < 2000) {
                String href = resolveUrl(book.id, m.group(1));
                String text = clean(m.group(2));
                if (text.matches(".*(第[零一二三四五六七八九十百千万0-9]+[章回节]|Chapter\\s*\\d+).*")) {
                    out.add(new Models.ChapterItem(href, text));
                }
            }
        }
        if (out.isEmpty()) throw new IllegalStateException("未从书源页面解析到章节目录");
        return out;
    }

    static String content(BookSourceManager.ManagedSource src, Models.ChapterItem ch) throws Exception {
        JSONObject def = new JSONObject(src.rawJson);
        String body = httpGet(ch.id, def.optString("header", ""));
        JSONObject rContent = def.optJSONObject("ruleContent");

        String text = "";
        if (rContent != null && body.trim().startsWith("{")) {
            text = extractJsonValue(new JSONObject(body), rContent.optString("content", ""));
        } else {
            // Try common novel content divs first
            Matcher div = Pattern.compile("(?is)<div[^>]+(?:id|class)=[\"'][^\"']*(?:content|chapter|read|txt)[^\"']*[\"'][^>]*>(.*?)</div>").matcher(body);
            if (div.find()) text = div.group(1);
            else text = body;
        }
        text = text.replaceAll("(?is)<(script|style|header|footer|title)\\b[^>]*>.*?</\\1>", "")
            .replaceAll("(?i)</?(?:p|br|div|h[1-6])\\b[^>]*>", "\n")
            .replaceAll("<[^>]*>", "");
        StringBuilder out = new StringBuilder();
        for (String line : text.split("[\\r\\n]+")) {
            String t = clean(line);
            if (t.isEmpty()) continue;
            if (out.length() > 0) out.append('\n');
            out.append('　').append(t);
        }
        if (out.length() < 5) throw new IllegalStateException("未从章节页面提取到可读正文");
        return out.toString();
    }

    private static String httpGet(String urlStr, String headerJson) throws IOException {
        HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
        conn.setConnectTimeout(15000);
        conn.setReadTimeout(20000);
        conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 11) AppleWebKit/537.36");
        if (headerJson != null && headerJson.trim().startsWith("{")) {
            try {
                JSONObject h = new JSONObject(headerJson);
                Iterator<String> it = h.keys();
                while (it.hasNext()) {
                    String k = it.next();
                    conn.setRequestProperty(k, h.optString(k));
                }
            } catch (Throwable ignored) {}
        }
        int code = conn.getResponseCode();
        if (code < 200 || code >= 300) throw new IOException("书源请求失败 HTTP " + code);
        try (InputStream in = conn.getInputStream();
             ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) != -1) bos.write(buf, 0, n);
            return bos.toString("UTF-8");
        }
    }

    private static List<Object> extractJsonList(Object root, String rule) {
        List<Object> out = new ArrayList<>();
        String r = rule == null ? "" : rule.trim();
        if (r.startsWith("$.")) r = r.substring(2);
        if (r.endsWith("[*]")) r = r.substring(0, r.length() - 3);
        Object cur = root;
        for (String seg : r.split("\\.")) {
            if (seg.isEmpty() || cur == null) continue;
            if (cur instanceof JSONObject) {
                cur = ((JSONObject) cur).opt(seg);
            } else {
                break;
            }
        }
        if (cur instanceof JSONArray) {
            JSONArray a = (JSONArray) cur;
            for (int i = 0; i < a.length(); i++) out.add(a.opt(i));
        }
        return out;
    }

    private static String extractJsonValue(JSONObject obj, String rule) {
        if (obj == null || rule == null || rule.trim().isEmpty()) return "";
        String r = rule.trim();
        String regexRep = null;
        if (r.contains("##")) {
            int idx = r.indexOf("##");
            regexRep = r.substring(idx + 2);
            r = r.substring(0, idx).trim();
        }
        if (r.startsWith("$.")) r = r.substring(2);
        Object cur = obj;
        for (String seg : r.split("\\.")) {
            if (seg.isEmpty() || cur == null) continue;
            if (cur instanceof JSONObject) cur = ((JSONObject) cur).opt(seg);
            else return "";
        }
        String val = cur == null ? "" : String.valueOf(cur);
        if (regexRep != null) {
            String[] parts = regexRep.split("##", 2);
            try {
                val = val.replaceAll(parts[0], parts.length > 1 ? parts[1] : "");
            } catch (Throwable ignored) {}
        }
        return val;
    }

    private static String resolveUrl(String base, String rel) {
        if (rel == null || rel.trim().isEmpty()) return "";
        String r = rel.trim();
        if (r.startsWith("http://") || r.startsWith("https://")) return r;
        try {
            return new URL(new URL(base), r).toString();
        } catch (Throwable e) {
            return r;
        }
    }

    private static String clean(String raw) {
        if (raw == null) return "";
        return Html.fromHtml(raw, Html.FROM_HTML_MODE_LEGACY).toString().replace('\u00a0', ' ').trim();
    }
}
