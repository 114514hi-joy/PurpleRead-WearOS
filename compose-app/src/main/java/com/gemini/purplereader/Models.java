package com.gemini.purplereader;

import java.util.*;

public final class Models {
    static final String SRC_FQ_NOVEL = "fq_novel";
    static final String SRC_FQ_MANGA = "fq_manga";
    static final String SRC_CLASSIC = "classic";

    public static final class SourceItem {
        final String id;
        final String name;
        final String desc;
        final boolean isComic;

        SourceItem(String id, String name, String desc, boolean isComic) {
            this.id = id;
            this.name = name;
            this.desc = desc;
            this.isComic = isComic;
        }
    }

    public static final class BookItem {
        final String sourceId;
        final String id;
        final String title;
        final String subtitle;
        final boolean isComic;
        final String coverUrl;

        BookItem(String sourceId, String id, String title, String subtitle, boolean isComic) {
            this(sourceId, id, title, subtitle, isComic, "");
        }

        BookItem(String sourceId, String id, String title, String subtitle, boolean isComic, String coverUrl) {
            this.sourceId = sourceId;
            this.id = id;
            this.title = title;
            this.subtitle = subtitle;
            this.isComic = isComic;
            this.coverUrl = coverUrl == null ? "" : coverUrl;
        }
    }

    public static final class ChapterItem {
        final String id;
        final String title;

        ChapterItem(String id, String title) {
            this.id = id;
            this.title = title;
        }
    }

    public static final class SearchResult {
        final List<BookItem> items = new ArrayList<>();
        int nextOffset = -1;
    }

    public static final class ComicPage {
        final String url;
        final int width;
        final int height;

        ComicPage(String url, int width, int height) {
            this.url = url;
            this.width = width;
            this.height = height;
        }
    }

    static List<SourceItem> defaultSources() {
        List<SourceItem> list = new ArrayList<>();
        list.add(new SourceItem(SRC_FQ_NOVEL, "番茄小说", "在线书源 · 直读与朗读", false));
        list.add(new SourceItem(SRC_FQ_MANGA, "番茄漫画", "在线书源 · 竖滑看漫", true));
        return list;
    }

    static List<BookItem> classicBooks() {
        return new ArrayList<>();
    }

    static List<ChapterItem> classicCatalog(String bookId) {
        return new ArrayList<>();
    }

    static String classicContent(String chapterId) {
        return "";
    }
}
