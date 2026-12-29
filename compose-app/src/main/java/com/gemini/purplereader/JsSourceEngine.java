package com.gemini.purplereader;

import android.content.Context;
import android.util.Base64;
import android.util.Log;
import app.cash.quickjs.QuickJs;
import java.io.*;
import java.net.CookieHandler;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.json.*;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;

/**
 * Runs MyACG & Venera JS book sources in-process using libquickjs.so backed by
 * REAL Jsoup (full CSS3 selector engine: :nth-child(n+2), :not(...), :matchText, etc.)
 * and a persistent CookieManager + GB18030/UTF-8 HTTP client.
 */
final class JsSourceEngine {
    static {
        if (CookieHandler.getDefault() == null) {
            CookieHandler.setDefault(new CookieManager(null, CookiePolicy.ACCEPT_ALL));
        }
    }

    public interface HostBridge {
        String httpGet(String url, String headersJson);
        String httpPost(String url, String body, String headersJson);
        String urlJoin(String base, String rel);
        String hmacSha256Hex(String b64Key, String data);
        String base64Decode(String b64);
        String decodeUri(String s);
        double stringToTime(String text, String pattern);
        // Jsoup-backed DOM bridge
        int domParse(String html, String baseUrl);
        String domSelect(int nodeId, String selector);
        int domSelectFirst(int nodeId, String selector);
        String domText(int nodeId);
        String domOwnText(int nodeId);
        String domHtml(int nodeId);
        String domOuterHtml(int nodeId);
        String domAttr(int nodeId, String key);
        String domAbsUrl(int nodeId, String key);
        int domParent(int nodeId);
        void log(String msg);
    }

    private static final class HostImpl implements HostBridge {
        private final AtomicInteger seq = new AtomicInteger(1);
        private final Map<Integer, Element> nodes = new ConcurrentHashMap<>();

        private int put(Element el) {
            if (el == null) return 0;
            int id = seq.incrementAndGet();
            nodes.put(id, el);
            return id;
        }

        private Element get(int id) {
            return id <= 0 ? null : nodes.get(id);
        }

        @Override
        public String httpGet(String urlStr, String headersJson) {
            return doHttp("GET", urlStr, null, headersJson);
        }

        @Override
        public String httpPost(String urlStr, String body, String headersJson) {
            return doHttp("POST", urlStr, body, headersJson);
        }

        private String doHttp(String method, String urlStr, String body, String headersJson) {
            JSONObject out = new JSONObject();
            try {
                // MyACG inline @header->k:v syntax (e.g. ".../api/manga/get?mid=1@header->referer:https://baozimh.org/")
                String inlineHeaderKey = null, inlineHeaderVal = null;
                int hdrIdx = urlStr.indexOf("@header->");
                if (hdrIdx > 0) {
                    String hdrPart = urlStr.substring(hdrIdx + 9);
                    urlStr = urlStr.substring(0, hdrIdx);
                    int colon = hdrPart.indexOf(':');
                    if (colon > 0) {
                        inlineHeaderKey = hdrPart.substring(0, colon).trim();
                        inlineHeaderVal = hdrPart.substring(colon + 1).trim();
                    }
                }
                // MyACG inline POST syntax: "http://example.com/search@post->key=value&k2=v2"
                int postIdx = urlStr.indexOf("@post->");
                if (postIdx > 0) {
                    method = "POST";
                    body = urlStr.substring(postIdx + 7);
                    urlStr = urlStr.substring(0, postIdx);
                }
                HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
                conn.setRequestMethod(method);
                conn.setConnectTimeout(12000);
                conn.setReadTimeout(18000);
                conn.setInstanceFollowRedirects(true);
                conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 11) AppleWebKit/537.36 Chrome/122.0 Mobile Safari/537.36");
                conn.setRequestProperty("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8");
                conn.setRequestProperty("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8");
                if (inlineHeaderKey != null && !inlineHeaderKey.isEmpty()) {
                    conn.setRequestProperty(inlineHeaderKey, inlineHeaderVal);
                }
                if ("POST".equals(method)) {
                    conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8");
                }
                if (headersJson != null && headersJson.trim().startsWith("{")) {
                    JSONObject h = new JSONObject(headersJson);
                    Iterator<String> it = h.keys();
                    while (it.hasNext()) {
                        String k = it.next();
                        String v = h.optString(k, "");
                        if (!v.isEmpty()) conn.setRequestProperty(k, v);
                    }
                }
                if ("POST".equals(method) && body != null) {
                    conn.setDoOutput(true);
                    byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
                    try (OutputStream os = conn.getOutputStream()) {
                        os.write(bytes);
                    }
                }
                int code = conn.getResponseCode();
                InputStream in = (code >= 200 && code < 400) ? conn.getInputStream() : conn.getErrorStream();
                String respBody = "";
                if (in != null) {
                    try (ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
                        byte[] buf = new byte[8192];
                        int n;
                        while ((n = in.read(buf)) != -1) bos.write(buf, 0, n);
                        respBody = decodeSmart(bos.toByteArray(), conn.getContentType());
                    } finally {
                        in.close();
                    }
                }
                Log.i("PurpleReadJS", "HTTP " + method + " " + code + " len=" + respBody.length() + " " + urlStr);
                out.put("code", code);
                out.put("status", code);
                out.put("body", respBody);
                out.put("url", conn.getURL().toString());
            } catch (Throwable e) {
                Log.w("PurpleReadJS", "HTTP ERR " + urlStr + " -> " + e.toString());
                try {
                    out.put("code", 0);
                    out.put("status", 0);
                    out.put("body", "");
                    out.put("error", e.getMessage() == null ? e.toString() : e.getMessage());
                } catch (Throwable ignored) {}
            }
            return out.toString();
        }

        private String decodeSmart(byte[] data, String contentType) {
            if (data == null || data.length == 0) return "";
            String ct = contentType == null ? "" : contentType.toLowerCase(Locale.US);
            if (ct.contains("gbk") || ct.contains("gb2312") || ct.contains("gb18030")) {
                try { return new String(data, "GB18030"); } catch (Throwable ignored) {}
            }
            String u = new String(data, StandardCharsets.UTF_8);
            if (u.contains("\uFFFD") || u.toLowerCase(Locale.US).contains("charset=gb")) {
                try { return new String(data, "GB18030"); } catch (Throwable ignored) {}
            }
            return u;
        }

        @Override
        public String urlJoin(String base, String rel) {
            if (rel == null || rel.isEmpty()) return base == null ? "" : base;
            if (rel.startsWith("http://") || rel.startsWith("https://")) return rel;
            try {
                return new URL(new URL(base), rel).toString();
            } catch (Throwable e) {
                return rel;
            }
        }

        @Override
        public String hmacSha256Hex(String b64Key, String data) {
            try {
                byte[] key = Base64.decode(b64Key, Base64.DEFAULT);
                Mac mac = Mac.getInstance("HmacSHA256");
                mac.init(new SecretKeySpec(key, "HmacSHA256"));
                byte[] raw = mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
                StringBuilder sb = new StringBuilder(raw.length * 2);
                for (byte b : raw) sb.append(String.format(Locale.US, "%02x", b & 0xFF));
                return sb.toString();
            } catch (Throwable e) {
                return "";
            }
        }

        @Override
        public String base64Decode(String b64) {
            try {
                return new String(Base64.decode(b64, Base64.DEFAULT), StandardCharsets.UTF_8);
            } catch (Throwable e) {
                return "";
            }
        }

        @Override
        public String decodeUri(String s) {
            try {
                return URLDecoder.decode(s == null ? "" : s, "UTF-8");
            } catch (Throwable e) {
                return s == null ? "" : s;
            }
        }

        @Override
        public double stringToTime(String text, String pattern) {
            try {
                Date d = new SimpleDateFormat(pattern, Locale.US).parse(text);
                return d == null ? 0.0 : (double) d.getTime();
            } catch (Throwable e) {
                return 0.0;
            }
        }

        @Override
        public int domParse(String html, String baseUrl) {
            Document doc = Jsoup.parse(html == null ? "" : html, baseUrl == null ? "" : baseUrl);
            return put(doc);
        }

        @Override
        public String domSelect(int nodeId, String selector) {
            Element el = get(nodeId);
            if (el == null || selector == null || selector.trim().isEmpty()) return "[]";
            try {
                Elements els = el.select(selector);
                JSONArray arr = new JSONArray();
                for (Element child : els) arr.put(put(child));
                return arr.toString();
            } catch (Throwable e) {
                Log.w("PurpleReadJS", "Jsoup select error [" + selector + "]: " + e.getMessage());
                return "[]";
            }
        }

        @Override
        public int domSelectFirst(int nodeId, String selector) {
            Element el = get(nodeId);
            if (el == null || selector == null || selector.trim().isEmpty()) return 0;
            try {
                return put(el.selectFirst(selector));
            } catch (Throwable e) {
                Log.w("PurpleReadJS", "Jsoup selectFirst error [" + selector + "]: " + e.getMessage());
                return 0;
            }
        }

        @Override public String domText(int nodeId) { Element e = get(nodeId); return e == null ? "" : e.text(); }
        @Override public String domOwnText(int nodeId) { Element e = get(nodeId); return e == null ? "" : e.ownText(); }
        @Override public String domHtml(int nodeId) { Element e = get(nodeId); return e == null ? "" : e.html(); }
        @Override public String domOuterHtml(int nodeId) { Element e = get(nodeId); return e == null ? "" : e.outerHtml(); }
        @Override public String domAttr(int nodeId, String key) { Element e = get(nodeId); return (e == null || key == null) ? "" : e.attr(key); }
        @Override public String domAbsUrl(int nodeId, String key) { Element e = get(nodeId); return (e == null || key == null) ? "" : e.absUrl(key); }
        @Override public int domParent(int nodeId) { Element e = get(nodeId); return e == null ? 0 : put(e.parent()); }

        @Override
        public void log(String msg) {
            Log.i("PurpleReadJS", String.valueOf(msg));
        }
    }

    private static final String HOST_SHIM_JS =
        "var console = { log: function(m){ _host.log(String(m)); }, warn: function(m){ _host.log(String(m)); }, error: function(m){ _host.log(String(m)); } };\n"
        + "if(!String.prototype.contains) String.prototype.contains=function(s){ return this.indexOf(s)!==-1; };\n"
        + "if(!String.prototype.equals) String.prototype.equals=function(s){ return String(this)===String(s); };\n"
        + "if(!String.prototype.equalsIgnoreCase) String.prototype.equalsIgnoreCase=function(s){ return String(this).toLowerCase()===String(s).toLowerCase(); };\n"
        + "if(!String.prototype.isEmpty) String.prototype.isEmpty=function(){ return this.length===0; };\n"
        + "function randomInt(a,b){ return Math.floor(Math.random()*(b-a+1))+a; }\n"
        + "function _wrapId(id){\n"
        + "  id = id|0;\n"
        + "  return {\n"
        + "    _id: id,\n"
        + "    text: function(){ return this._id ? _host.domText(this._id) : ''; },\n"
        + "    ownText: function(){ return this._id ? _host.domOwnText(this._id) : ''; },\n"
        + "    html: function(){ return this._id ? _host.domHtml(this._id) : ''; },\n"
        + "    outerHtml: function(){ return this._id ? _host.domOuterHtml(this._id) : ''; },\n"
        + "    toString: function(){ return this._id ? _host.domOuterHtml(this._id) : ''; },\n"
        + "    attr: function(k){ return this._id ? _host.domAttr(this._id, String(k)) : ''; },\n"
        + "    absUrl: function(k){ return this._id ? _host.domAbsUrl(this._id, String(k)) : ''; },\n"
        + "    parent: function(){ var pid=this._id?_host.domParent(this._id):0; return pid?_wrapId(pid):null; },\n"
        + "    select: function(sel){\n"
        + "      var ids = this._id ? JSON.parse(_host.domSelect(this._id, String(sel))) : [];\n"
        + "      return {\n"
        + "        _a: ids,\n"
        + "        size: function(){ return this._a.length; },\n"
        + "        length: ids.length,\n"
        + "        get: function(i){ return _wrapId(this._a[i]||0); },\n"
        + "        first: function(){ return _wrapId(this._a.length?this._a[0]:0); },\n"
        + "        last: function(){ return _wrapId(this._a.length?this._a[this._a.length-1]:0); },\n"
        + "        text: function(){ return this._a.map(function(x){return _host.domText(x);}).join(' '); },\n"
        + "        html: function(){ return this._a.map(function(x){return _host.domHtml(x);}).join('\\n'); },\n"
        + "        outerHtml: function(){ return this._a.map(function(x){return _host.domOuterHtml(x);}).join('\\n'); },\n"
        + "        toString: function(){ return this._a.map(function(x){return _host.domOuterHtml(x);}).join('\\n'); }\n"
        + "      };\n"
        + "    },\n"
        + "    selectFirst: function(sel){ var rid=this._id?_host.domSelectFirst(this._id, String(sel)):0; return rid?_wrapId(rid):null; }\n"
        + "  };\n"
        + "}\n"
        + "var JavaUtils = {\n"
        + "  urlJoin: function(b,r){ return _host.urlJoin(String(b||''), String(r||'')); },\n"
        + "  base64Decode: function(s){ return _host.base64Decode(String(s||'')); },\n"
        + "  bytesToStr: function(s){ return String(s||''); },\n"
        + "  decodeURI: function(s){ return _host.decodeUri(String(s||'')); },\n"
        + "  stringToTime: function(t,p){ return _host.stringToTime(String(t||''), String(p||'yyyy-MM-dd HH:mm:ss')); },\n"
        + "  getManifest: function(){ var o={}; try{o=(typeof manifest==='function')?JSON.parse(manifest()):{};}catch(e){} return { _o:o, getBaseUrl:function(){return this._o.baseUrl||'';}, getName:function(){return this._o.name||'';}, getId:function(){return this._o.id||0;}, toString:function(){return JSON.stringify(this._o);} }; },\n"
        + "  getPreference: function(){\n"
        + "    return {\n"
        + "      getString: function(k,d){ return d!==undefined?String(d):''; },\n"
        + "      getBoolean: function(k,d){ return d!==undefined?Boolean(d):false; },\n"
        + "      getInt: function(k,d){ return d!==undefined?(d|0):0; },\n"
        + "      getLong: function(k,d){ return d!==undefined?d:0; },\n"
        + "      getFloat: function(k,d){ return d!==undefined?d:0; },\n"
        + "      edit: function(){ return { putString:function(){return this;}, putBoolean:function(){return this;}, putInt:function(){return this;}, apply:function(){}, commit:function(){return true;} }; }\n"
        + "    };\n"
        + "  },\n"
        + "  httpRequest: function(url, cfg){\n"
        + "    var hdr = (cfg && cfg.headers) ? JSON.stringify(cfg.headers) : '{}';\n"
        + "    var raw = JSON.parse((cfg && cfg.method==='POST') ? _host.httpPost(String(url), String(cfg.body||''), hdr) : _host.httpGet(String(url), hdr));\n"
        + "    return {\n"
        + "      code: function(){ return raw.code||0; },\n"
        + "      body: function(){\n"
        + "        return {\n"
        + "          string: function(){ return raw.body||''; },\n"
        + "          cssDocument: function(){ return _wrapId(_host.domParse(raw.body||'', raw.url||String(url))); }\n"
        + "        };\n"
        + "      }\n"
        + "    };\n"
        + "  }\n"
        + "};\n"
        + "var Convert = { decodeBase64: function(s){ return s; }, encodeUtf8: function(s){ return String(s); }, hmacString: function(k,d,a){ return _host.hmacSha256Hex(String(k), String(d)); } };\n"
        + "var Network = {\n"
        + "  get: function(url, headers){ var raw=JSON.parse(_host.httpGet(String(url), JSON.stringify(headers||{}))); return { status: raw.status||0, body: raw.body||'' }; },\n"
        + "  post: function(url, headers, body){ var raw=JSON.parse(_host.httpPost(String(url), String(body||''), JSON.stringify(headers||{}))); return { status: raw.status||0, body: raw.body||'' }; }\n"
        + "};\n"
        + "function ComicSource(){ this._data={}; }\n"
        + "ComicSource.prototype.loadData = function(k){ return this._data[k]||''; };\n"
        + "ComicSource.prototype.saveData = function(k,v){ this._data[k]=v; };\n"
        + "ComicSource.prototype.loadSetting = function(k){ return ''; };\n";

    static Models.SearchResult recommendSource(Context ctx, BookSourceManager.ManagedSource src) throws Exception {
        if (BookSourceManager.KIND_MYACG.equals(src.kind)) {
            Models.SearchResult found = findMyAcg(ctx, src);
            if (!found.items.isEmpty()) return found;
            // Parse the source's own homepage for hot/featured book links instead of searching a literal genre word
            Models.SearchResult home = scrapeOwnHomepage(ctx, src);
            if (!home.items.isEmpty()) return home;
            return new Models.SearchResult();
        }
        if (BookSourceManager.KIND_VENERA.equals(src.kind)) {
            JSONObject meta = new JSONObject(src.rawJson);
            String key = meta.optString("key", "");
            if ("manga_dex".equals(key)) {
                return recommendMangaDex(src);
            }
            return probeVenera(ctx, src, "a");
        }
        return new Models.SearchResult();
    }

    static Models.SearchResult scrapeOwnHomepage(Context ctx, BookSourceManager.ManagedSource src) {
        Models.SearchResult res = new Models.SearchResult();
        try {
            String baseUrl = src.baseUrl == null ? "" : src.baseUrl.trim();
            if (!baseUrl.startsWith("http")) return res;
            String resp = new HostImpl().httpGet(baseUrl, "{}");
            JSONObject env = new JSONObject(resp);
            if (env.optInt("code") != 200) return res;
            Document doc = Jsoup.parse(env.optString("body", ""), baseUrl);
            HashSet<String> seen = new HashSet<>();
            List<Models.BookItem> withCover = new ArrayList<>();
            List<Models.BookItem> noCover = new ArrayList<>();
            for (Element a : doc.select("a[href]")) {
                String href = a.absUrl("href");
                String title = a.text().trim();
                if (title.length() < 2 || title.length() > 24) continue;
                if (title.matches(".*(首页|登录|注册|书架|排行|分类|搜索|联系|版权|更多|关于|最新|全部|点击|返回|导航|玄幻|都市|仙侠|历史|科幻|网游|言情|完本|推荐|收藏|阅读|开始|章节|目录|留言|投诉|帮助).*")) continue;
                if (!href.startsWith(baseUrl) || href.equals(baseUrl) || href.equals(baseUrl + "/")) continue;
                String low = href.toLowerCase(Locale.US);
                if (low.contains("search") || low.contains("login") || low.contains("javascript") || low.contains("#")
                    || low.contains("/sort") || low.contains("/rank") || low.contains("/top") || low.contains("/tag")
                    || low.contains("/author") || low.contains("/fenlei") || low.contains("/list") || low.contains("/class")
                    || low.contains("/category") || low.contains("/user") || low.contains("/modules/") || low.contains(".php")
                    || low.endsWith(".html") && low.matches(".*/\\d+\\.html$")) {
                    continue;
                }
                String cover = findNearbyCover(a);
                boolean looksLikeBook = !cover.isEmpty()
                    || low.contains("/book/") || low.contains("/novel/") || low.contains("/manga/")
                    || low.matches(".*/\\d{3,}/?$") || low.matches(".*/[a-z0-9_-]+_\\d+/?$");
                if (!looksLikeBook) continue;
                if (seen.add(href)) {
                    Models.BookItem item = new Models.BookItem(src.id, href, title, src.name + " · 首页推荐", src.isComic, cover);
                    if (!cover.isEmpty()) withCover.add(item);
                    else noCover.add(item);
                    if (withCover.size() >= 10) break;
                }
            }
            res.items.addAll(withCover);
            for (Models.BookItem it : noCover) {
                if (res.items.size() >= 10) break;
                res.items.add(it);
            }
        } catch (Throwable e) {
            Log.w("PurpleReadJS", src.name + " homepage scrape skip: " + e.getMessage());
        }
        return res;
    }

    private static String findNearbyCover(Element a) {
        Element[] scopes = {
            a,
            a.parent(),
            (a.parent() != null ? a.parent().parent() : null)
        };
        for (int s = 0; s < scopes.length; s++) {
            Element scope = scopes[s];
            if (scope == null) continue;
            // Avoid grabbing unrelated site logo/banner from huge wrapper divs
            if (s == 2 && scope.select("a[href]").size() > 6) continue;
            Elements imgs = scope.select("img");
            if (imgs.isEmpty()) continue;
            Element img = imgs.first();
            String url = img.absUrl("data-original");
            if (url.isEmpty()) url = img.absUrl("data-src");
            if (url.isEmpty()) url = img.absUrl("data-lazy");
            if (url.isEmpty()) url = img.absUrl("src");
            if (url.startsWith("http://") || url.startsWith("https://")) {
                String low = url.toLowerCase(Locale.US);
                if (!low.contains("logo") && !low.contains("icon") && !low.contains("avatar") && !low.contains("nopic")) {
                    return url;
                }
            }
        }
        return "";
    }

    static Models.SearchResult findMyAcg(Context ctx, BookSourceManager.ManagedSource src) {
        return findMyAcg(ctx, src, "");
    }

    static Models.SearchResult findMyAcg(Context ctx, BookSourceManager.ManagedSource src, String desiredCategory) {
        Models.SearchResult res = new Models.SearchResult();
        QuickJs qjs = null;
        try {
            String file = new JSONObject(src.rawJson).optString("file", "");
            String script = readAsset(ctx, "myacg/" + file);
            qjs = QuickJs.create();
            qjs.set("_host", HostBridge.class, new HostImpl());
            qjs.evaluate(HOST_SHIM_JS, "shim.js");
            qjs.evaluate(script, file);
            // Read manifest().findList properly and pass exact positional arguments to find(...)
            String jsCall =
                "(function(){"
                + "if(typeof find!=='function') return '[]';"
                + "var want = " + JSONObject.quote(desiredCategory == null ? "" : desiredCategory) + ";"
                + "var args = [];"
                + "try{"
                + "  var mf = JSON.parse(manifest());"
                + "  var fl = mf.findList || mf.find || mf.findMap;"
                + "  if(fl && typeof fl === 'object'){"
                + "    var cat = fl.category || {};"
                + "    var paramNames = null;"
                + "    var fk = Object.keys(fl);"
                + "    for(var i=0;i<fk.length;i++){"
                + "      if(fk[i]!=='category' && Array.isArray(fl[fk[i]])){ paramNames = fl[fk[i]]; break; }"
                + "    }"
                + "    if(paramNames && paramNames.length > 0){"
                + "      for(var p=0;p<paramNames.length;p++){"
                + "        var pname = paramNames[p];"
                + "        var map = cat[pname];"
                + "        var val = '';"
                + "        if(map && typeof map==='object'){"
                + "          var mks = Object.keys(map);"
                + "          if(want && map[want] !== undefined){ val = String(map[want]); }"
                + "          else if(want){ for(var mk=0;mk<mks.length;mk++){ if(mks[mk].indexOf(want)!==-1){ val=String(map[mks[mk]]); break; } } }"
                + "          if(val==='' && mks.length>0){ val = String(map[mks[0]]); }"
                + "        }"
                + "        args.push(val);"
                + "      }"
                + "    }"
                + "  }"
                + "}catch(e){}"
                + "var r = args.length ? find.apply(null, args) : find('');"
                + "return (typeof r==='string')?r:JSON.stringify(r||[]);"
                + "})()";
            Object ret = qjs.evaluate(jsCall, "find.js");
            String jsonStr = ret == null ? "[]" : String.valueOf(ret);
            Log.i("PurpleReadJS", src.name + " find(" + desiredCategory + ") len=" + jsonStr.length());
            JSONArray arr = new JSONArray(jsonStr);
            for (int i = 0; i < arr.length() && res.items.size() < 20; i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                String name = o.optString("name", "").trim();
                String url = o.optString("url", "").trim();
                if (name.isEmpty() || url.isEmpty()) continue;
                String sub = o.optString("author", o.optString("summary", "")).trim();
                String cover = o.optString("coverUrl", "").trim();
                res.items.add(new Models.BookItem(src.id, url, name, sub, src.isComic, cover));
            }
        } catch (Throwable e) {
            Log.w("PurpleReadJS", src.name + " find() skip: " + e.getMessage());
        } finally {
            if (qjs != null) qjs.close();
        }
        return res;
    }

    static Models.SearchResult recommendMangaDex(BookSourceManager.ManagedSource src) throws Exception {
        Models.SearchResult res = new Models.SearchResult();
        String api = "https://api.mangadex.org/manga?order[followedCount]=desc&limit=10&includes[]=cover_art&contentRating[]=safe&contentRating[]=suggestive";
        String resp = new HostImpl().httpGet(api, "{}");
        JSONObject env = new JSONObject(resp);
        if (env.optInt("code") != 200) {
            throw new IllegalStateException("MangaDex 接口暂不可达（HTTP " + env.optInt("code") + "）");
        }
        JSONArray data = new JSONObject(env.optString("body", "{}")).optJSONArray("data");
        if (data == null) return res;
        for (int i = 0; i < data.length(); i++) {
            JSONObject item = data.optJSONObject(i);
            if (item == null) continue;
            String id = item.optString("id", "");
            JSONObject attrs = item.optJSONObject("attributes");
            JSONObject titles = attrs == null ? null : attrs.optJSONObject("title");
            String title = titles == null ? "" : titles.optString("zh", titles.optString("en", titles.optString("ja-ro", "")));
            if (title.isEmpty() || id.isEmpty()) continue;
            String coverUrl = "";
            JSONArray rels = item.optJSONArray("relationships");
            if (rels != null) {
                for (int j = 0; j < rels.length(); j++) {
                    JSONObject rel = rels.optJSONObject(j);
                    if (rel != null && "cover_art".equals(rel.optString("type"))) {
                        JSONObject rat = rel.optJSONObject("attributes");
                        String fn = rat == null ? "" : rat.optString("fileName", "");
                        if (!fn.isEmpty()) {
                            coverUrl = "https://uploads.mangadex.org/covers/" + id + "/" + fn + ".256.jpg";
                        }
                        break;
                    }
                }
            }
            res.items.add(new Models.BookItem(src.id, "https://mangadex.org/title/" + id, title, "MangaDex 热门榜", true, coverUrl));
        }
        return res;
    }

    static Models.SearchResult searchMyAcg(Context ctx, BookSourceManager.ManagedSource src, String query) throws Exception {
        String file = new JSONObject(src.rawJson).optString("file", "");
        String script = readAsset(ctx, "myacg/" + file);
        Models.SearchResult res = new Models.SearchResult();

        QuickJs qjs = QuickJs.create();
        try {
            qjs.set("_host", HostBridge.class, new HostImpl());
            qjs.evaluate(HOST_SHIM_JS, "shim.js");
            qjs.evaluate(script, file);
            Object ret = qjs.evaluate("typeof search==='function' ? search(" + JSONObject.quote(query) + ") : '[]'", "run.js");
            String jsonStr = ret == null ? "[]" : String.valueOf(ret);
            Log.i("PurpleReadJS", src.name + " search len=" + jsonStr.length());
            JSONArray arr = new JSONArray(jsonStr);
            for (int i = 0; i < arr.length() && res.items.size() < 25; i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                String name = o.optString("name", "").trim();
                String url = o.optString("url", "").trim();
                if (name.isEmpty() || url.isEmpty()) continue;
                String sub = o.optString("author", o.optString("summary", "")).trim();
                String cover = o.optString("coverUrl", "").trim();
                res.items.add(new Models.BookItem(src.id, url, name, sub, src.isComic, cover));
            }
        } catch (Throwable e) {
            Log.w("PurpleReadJS", src.name + " JS error: " + e.getMessage(), e);
            throw new IllegalStateException(src.name + " 执行失败：" + (e.getMessage() == null ? e.toString() : e.getMessage()));
        } finally {
            qjs.close();
        }
        if (res.items.isEmpty()) {
            throw new IllegalStateException(src.name + " 未返回结果（可能站点需要代理/域名变更或反爬拦截）");
        }
        return res;
    }

    private static final Map<String, String[]> DETAIL_META_CACHE = new ConcurrentHashMap<>();

    static String[] cachedMetaMyAcg(Models.BookItem book) {
        if (book == null) return null;
        return DETAIL_META_CACHE.get(book.sourceId + "|" + book.id);
    }

    static List<Models.ChapterItem> detailMyAcg(Context ctx, BookSourceManager.ManagedSource src, Models.BookItem book) throws Exception {
        String file = new JSONObject(src.rawJson).optString("file", "");
        String script = readAsset(ctx, "myacg/" + file);
        List<Models.ChapterItem> out = new ArrayList<>();
        QuickJs qjs = QuickJs.create();
        try {
            qjs.set("_host", HostBridge.class, new HostImpl());
            qjs.evaluate(HOST_SHIM_JS, "shim.js");
            qjs.evaluate(script, file);
            Object ret = qjs.evaluate("typeof detail==='function' ? detail(" + JSONObject.quote(book.id) + ") : '{}'", "detail.js");
            JSONObject obj = new JSONObject(ret == null ? "{}" : String.valueOf(ret));
            String cover = obj.optString("coverUrl", "").trim();
            if (!cover.startsWith("http://") && !cover.startsWith("https://")) cover = "";
            String summary = obj.optString("summary", "").trim();
            String author = obj.optString("author", "").trim();
            String intro = summary.isEmpty() ? author : (author.isEmpty() ? summary : (author + "\n\n" + summary));
            if (!cover.isEmpty() || !intro.isEmpty()) {
                DETAIL_META_CACHE.put(book.sourceId + "|" + book.id, new String[]{intro, cover});
            }
            JSONArray tocs = obj.optJSONArray("tocs");
            if (tocs != null) {
                for (int t = 0; t < tocs.length() && out.isEmpty(); t++) {
                    JSONObject toc = tocs.optJSONObject(t);
                    if (toc == null) continue;
                    // Support BOTH "chapters" (plural, standard MyACG) and "chapter" (singular)
                    JSONArray chs = toc.optJSONArray("chapters");
                    if (chs == null) chs = toc.optJSONArray("chapter");
                    if (chs != null) {
                        for (int i = 0; i < chs.length(); i++) {
                            JSONObject c = chs.optJSONObject(i);
                            if (c == null) continue;
                            String n = c.optString("name", "第 " + (i + 1) + " 章");
                            String u = c.optString("url", "");
                            if (!u.isEmpty()) out.add(new Models.ChapterItem(u, n));
                        }
                    }
                }
            }
            if (out.isEmpty()) {
                Log.w("PurpleReadJS", src.name + " detail returned no chapters: " + obj.toString().substring(0, Math.min(200, obj.toString().length())));
            }
        } finally {
            qjs.close();
        }
        if (out.isEmpty()) throw new IllegalStateException("该 JS 书源未解析到目录，可能站点结构已变更或需代理访问");
        return out;
    }

    static List<Models.ComicPage> comicPagesMyAcg(Context ctx, BookSourceManager.ManagedSource src, Models.ChapterItem ch) throws Exception {
        String file = new JSONObject(src.rawJson).optString("file", "");
        String script = readAsset(ctx, "myacg/" + file);
        List<Models.ComicPage> out = new ArrayList<>();
        QuickJs qjs = QuickJs.create();
        try {
            qjs.set("_host", HostBridge.class, new HostImpl());
            qjs.evaluate(HOST_SHIM_JS, "shim.js");
            qjs.evaluate(script, file);
            Object ret = qjs.evaluate("typeof content==='function' ? content(" + JSONObject.quote(ch.id) + ") : '[]'", "comic.js");
            String raw = ret == null ? "" : String.valueOf(ret).trim();
            Log.i("PurpleReadJS", src.name + " comic content len=" + raw.length());
            if (raw.startsWith("[")) {
                JSONArray arr = new JSONArray(raw);
                for (int i = 0; i < arr.length(); i++) {
                    String u = arr.optString(i, "").trim();
                    if (u.startsWith("http://") || u.startsWith("https://")) {
                        out.add(new Models.ComicPage(u, 0, 0));
                    }
                }
            } else {
                // Parse <img src="..."> or raw URLs
                java.util.regex.Matcher m = java.util.regex.Pattern.compile("https?://[^\\s\"'<>]+\\.(?:jpg|jpeg|png|webp|avif)(?:\\?[^\\s\"'<>]*)?", java.util.regex.Pattern.CASE_INSENSITIVE).matcher(raw);
                while (m.find() && out.size() < 200) {
                    out.add(new Models.ComicPage(m.group(), 0, 0));
                }
            }
        } finally {
            qjs.close();
        }
        if (out.isEmpty()) throw new IllegalStateException("未能从该漫画章节提取到图片地址");
        return out;
    }

    static String contentMyAcg(Context ctx, BookSourceManager.ManagedSource src, Models.ChapterItem ch) throws Exception {
        String file = new JSONObject(src.rawJson).optString("file", "");
        String script = readAsset(ctx, "myacg/" + file);
        QuickJs qjs = QuickJs.create();
        try {
            qjs.set("_host", HostBridge.class, new HostImpl());
            qjs.evaluate(HOST_SHIM_JS, "shim.js");
            qjs.evaluate(script, file);
            Object ret = qjs.evaluate("typeof content==='function' ? content(" + JSONObject.quote(ch.id) + ") : ''", "content.js");
            String raw = ret == null ? "" : String.valueOf(ret).trim();
            // Clean HTML returned by MyACG content() into readable indented paragraphs
            raw = raw.replaceAll("(?is)<(script|style|header|footer|title)\\b[^>]*>.*?</\\1>", "")
                .replaceAll("(?i)</?(?:p|br|div|h[1-6]|li)\\b[^>]*>", "\n");
            raw = Jsoup.parse(raw).wholeText();
            StringBuilder cleanOut = new StringBuilder();
            for (String line : raw.split("[\\r\\n]+")) {
                String t = line.replace('\u00a0', ' ').trim();
                if (t.isEmpty()) continue;
                if (cleanOut.length() > 0) cleanOut.append('\n');
                cleanOut.append('　').append(t);
            }
            String text = cleanOut.toString();
            if (text.length() < 5) throw new IllegalStateException("未提取到章节正文");
            return text;
        } finally {
            qjs.close();
        }
    }

    static Models.SearchResult probeVenera(Context ctx, BookSourceManager.ManagedSource src, String query) throws Exception {
        JSONObject meta = new JSONObject(src.rawJson);
        if ("manga_dex".equals(meta.optString("key"))) {
            return recommendMangaDex(src);
        }
        throw new IllegalStateException(src.name + " 需要登录/签名或独立 Venera 异步环境");
    }

    private static String readAsset(Context ctx, String path) throws IOException {
        try (InputStream in = ctx.getAssets().open(path);
             ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) != -1) bos.write(buf, 0, n);
            return bos.toString(StandardCharsets.UTF_8.name());
        }
    }
}
