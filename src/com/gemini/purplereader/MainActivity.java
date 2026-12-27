package com.gemini.purplereader;

import android.app.Activity;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;

public class MainActivity extends Activity {
    // Palette faithfully matched to the real H2Read Wear OS frontend
    private static final int BG_BLACK = 0xFF000000;
    private static final int BG_PAPER = 0xFFF4EFE4;

    private static final int SURFACE_CARD = 0xFF2B2731;
    private static final int SURFACE_CARD_ACTIVE = 0xFF42325C;
    private static final int ACCENT = 0xFFDFCCFF;
    private static final int ACCENT_DARK_TEXT = 0xFF1B112B;
    private static final int TEXT_WHITE = 0xFFFFFFFF;
    private static final int TEXT_MUTED = 0xFFAFA7B8;
    private static final int TEXT_DIM = 0xFF6E6876;
    private static final int TEXT_PAPER = 0xFF2B241D;
    private static final int TEXT_PAPER_MUTED = 0xFF6B5D4D;
    private static final int RIPPLE_LIGHT = 0x55886ACF;
    private static final int RIPPLE_DARK = 0x559C8AE5;

    private static final int PAGE_HOME = 0;
    private static final int PAGE_RESOURCES = 1;
    private static final int PAGE_DISCOVER = 2;
    private static final int PAGE_HISTORY = 3;
    private static final int PAGE_SOURCES = 4;
    private static final int PAGE_SEARCH = 5;
    private static final int PAGE_RESULTS = 6;
    private static final int PAGE_DETAIL = 7;
    private static final int PAGE_CATALOG = 8;
    private static final int PAGE_JUMP = 9;
    private static final int PAGE_READER = 10;
    private static final int PAGE_COMIC = 11;
    private static final int PAGE_SETTINGS = 12;
    private static final int PAGE_STYLE = 13;
    private static final int PAGE_TTS = 14;
    private static final int PAGE_TONES = 15;
    private static final int PAGE_DOWNLOADS = 16;
    private static final int PAGE_BOOKMARKS = 17;
    private static final int PAGE_IMPORT = 18;
    private static final int PAGE_LOADING = 19;
    private static final int PAGE_DL_PICKER = 20;

    private static final String PREFS = "purple_reader_prefs";

    private final ExecutorService io = Executors.newFixedThreadPool(3);
    private final Handler main = new Handler(Looper.getMainLooper());
    private final android.util.LruCache<String, Bitmap> coverCache = new android.util.LruCache<>(48);
    private SharedPreferences prefs;
    private LocalStore store;
    private BookSourceManager sourceManager;
    private SpeechPlayer speech;
    private AudioEngine audio;

    private FrameLayout rootOverlay;
    private LinearLayout rootFrame;
    private LinearLayout topBar;
    private ComicPanZoomLayout zoomFrame;
    private ScrollView scroll;
    private LinearLayout body;
    private LinearLayout readerOverlay;
    private boolean readerControlsVisible;

    private int page = PAGE_HOME;
    private Runnable backAction;
    private int requestSeq;

    // Navigation & data state
    private final List<Models.SourceItem> sources = Models.defaultSources();
    private Models.SourceItem currentSource;
    private boolean sourceTabComic;
    private boolean discoverTabComic;
    private String discoverCategory = "全部推荐";
    private int discoverFetchSeq;
    private boolean discoverLoading;
    private final Map<String, List<Models.BookItem>> discoverNovelCache = new LinkedHashMap<>();
    private final Map<String, List<Models.BookItem>> discoverComicCache = new LinkedHashMap<>();
    private final List<String> discoverFailedSources = new ArrayList<>();
    private LinearLayout discoverContentBox;
    private TextView discoverStatusView;
    private String keyword = "";
    private final List<Models.BookItem> searchBooks = new ArrayList<>();
    private final List<Integer> pageOffsets = new ArrayList<>();
    private int searchPageIdx;
    private int nextOffset = -1;

    private Models.BookItem currentBook;
    private String currentIntro = "";
    private final List<Models.ChapterItem> catalog = new ArrayList<>();
    private int chapterIdx;
    private int catalogStart;
    private String chapterText = "";
    private final List<Models.ComicPage> comicPages = new ArrayList<>();

    // Official Fanqie audio state
    private final List<AudioEngine.VoiceTone> tones = new ArrayList<>();
    private String selectedToneId = "0";
    private String selectedToneName = "默认音色";
    private String lastAudioStatus = "未播放";
    private TextView audioStatusView;
    private TextView audioPlayBtn;
    private TextView loadingNoteView;
    private final Set<Integer> dlSelected = new LinkedHashSet<>();
    private int dlPickerPage = 0;
    private int dlRangeStart = -1;
    private SeekBar audioSeek;
    private TextView audioTimeView;
    private boolean userSeeking;

    // Preferences
    private int fontSizeSp = 17;
    private float lineMult = 1.52f;
    private int themeIdx = 0; // 0: 纯黑夜间, 2: 暖纸护眼
    private float uiScale = 1.0f; // 整体 UI 缩放比例 (0.75 .. 1.35)

    // TTS UI refs
    private TextView ttsPageStatus;
    private TextView ttsPagePreview;
    private TextView ttsPlayBtn;
    private String lastTtsStatus = "点击开始朗读本章";
    private String lastTtsPreview = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        store = new LocalStore(this);
        sourceManager = new BookSourceManager(this);
        fontSizeSp = prefs.getInt("font_size", 17);
        lineMult = prefs.getFloat("line_mult", 1.52f);
        themeIdx = prefs.getInt("theme_idx", 0);
        uiScale = prefs.getFloat("ui_scale", 1.0f);
        selectedToneId = prefs.getString("tone_id", "0");
        selectedToneName = prefs.getString("tone_name", "默认音色");
        currentSource = sources.get(0);

        speech = new SpeechPlayer(this, new TtsUiListener());
        audio = new AudioEngine(this, new AudioUiListener());
        float savedSpeed = prefs.getFloat("audio_speed", 1.0f);
        if (savedSpeed >= 0.5f && savedSpeed <= 3.5f && Math.abs(savedSpeed - 1.0f) > 0.01f) {
            audio.setSpeed(savedSpeed);
            speech.setSpeed(savedSpeed);
        }

        rootOverlay = new FrameLayout(this);
        rootOverlay.setBackgroundColor(BG_BLACK);

        rootFrame = new LinearLayout(this);
        rootFrame.setOrientation(LinearLayout.VERTICAL);
        rootFrame.setBackgroundColor(BG_BLACK);

        topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        rootFrame.addView(topBar, new LinearLayout.LayoutParams(-1, -2));

        scroll = new ScrollView(this);
        scroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        scroll.setVerticalScrollBarEnabled(false);
        MochiUi.enableRotaryScroll(scroll, getResources().getDisplayMetrics().density);
        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(body, new ScrollView.LayoutParams(-1, -2));

        zoomFrame = new ComicPanZoomLayout(this, scroll);
        zoomFrame.addView(scroll, new FrameLayout.LayoutParams(-1, -1));
        rootFrame.addView(zoomFrame, new LinearLayout.LayoutParams(-1, 0, 1f));

        rootOverlay.addView(rootFrame, new FrameLayout.LayoutParams(-1, -1));
        setContentView(rootOverlay);
        showHome();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (speech != null) speech.release();
        if (audio != null) audio.stop();
        io.shutdownNow();
    }

    @Override
    public void onBackPressed() {
        if (page == PAGE_READER && readerControlsVisible) {
            toggleReaderOverlay(false);
            return;
        }
        if (backAction != null) {
            backAction.run();
        } else if (page != PAGE_HOME) {
            showHome();
        } else {
            super.onBackPressed();
        }
    }

    // ---------- Scaled Dimension Helpers (overall UI zoom) ----------

    private int dp(float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v * uiScale, getResources().getDisplayMetrics()));
    }

    private float sp(float v) {
        return v * uiScale;
    }

    private GradientDrawable roundRect(int color, float radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radiusDp));
        return d;
    }

    private RippleDrawable ripple(int bgColor, int rippleColor, float radiusDp) {
        float density = getResources().getDisplayMetrics().density;
        boolean isPrimary = (bgColor == ACCENT);
        boolean isActive = (bgColor == SURFACE_CARD_ACTIVE);
        return MochiUi.glassRipple(bgColor, rippleColor, dp(radiusDp), density, isPrimary, isActive);
    }

    private TextView label(String text, float sizeSp, int color, boolean bold) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp(sizeSp));
        tv.setTextColor(color);
        if (bold) tv.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return tv;
    }

    private String clockNow() {
        return new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date());
    }

    private String fmtMs(int ms) {
        int s = Math.max(0, ms / 1000);
        return String.format(Locale.US, "%d:%02d", s / 60, s % 60);
    }

    private void removeReaderOverlay() {
        if (readerOverlay != null) {
            rootOverlay.removeView(readerOverlay);
            readerOverlay = null;
        }
        readerControlsVisible = false;
    }

    private void initPage(int nextPage, String title, Runnable onBack, boolean centeredTitle) {
        page = nextPage;
        backAction = onBack;
        ttsPageStatus = null;
        ttsPagePreview = null;
        ttsPlayBtn = null;
        audioStatusView = null;
        audioPlayBtn = null;
        audioSeek = null;
        audioTimeView = null;
        removeReaderOverlay();

        int bg = (nextPage == PAGE_READER && themeIdx == 2) ? BG_PAPER : BG_BLACK;
        int titleColor = (nextPage == PAGE_READER && themeIdx == 2) ? TEXT_PAPER : TEXT_WHITE;
        rootOverlay.setBackgroundColor(bg);
        rootFrame.setBackgroundColor(bg);

        topBar.removeAllViews();
        body.removeAllViews();

        loadingNoteView = null;
        if (nextPage == PAGE_READER) {
            topBar.setVisibility(View.GONE);
            body.setPadding(dp(18), dp(10), dp(18), dp(18));
        } else if (nextPage == PAGE_HOME) {
            topBar.setVisibility(View.GONE);
            body.setPadding(dp(10), dp(14), dp(10), dp(26));
            LinearLayout headWrap = new LinearLayout(this);
            headWrap.setOrientation(LinearLayout.VERTICAL);
            headWrap.setGravity(Gravity.CENTER_HORIZONTAL);
            headWrap.setPadding(0, dp(2), 0, dp(12));
            TextView clockChip = label(clockNow(), 11.5f, 0xFFD9CBEF, true);
            clockChip.setGravity(Gravity.CENTER);
            clockChip.setPadding(dp(10), dp(2), dp(10), dp(2));
            clockChip.setBackground(MochiUi.glassSurface(0xFF282231, 0xFF1A1621, 0x30FFFFFF, 0x08FFFFFF, dp(999), dp(0.8f)));
            headWrap.addView(clockChip, new LinearLayout.LayoutParams(-2, -2));
            TextView head = label(title, 20, titleColor, true);
            head.setGravity(Gravity.CENTER);
            head.setPadding(0, dp(6), 0, 0);
            headWrap.addView(head, new LinearLayout.LayoutParams(-1, -2));
            body.addView(headWrap, new LinearLayout.LayoutParams(-1, -2));
        } else {
            topBar.setVisibility(View.VISIBLE);
            topBar.setPadding(dp(8), dp(10), dp(10), dp(6));
            if (onBack != null) {
                ImageView back = new ImageView(this);
                back.setImageResource(R.drawable.ic_back);
                back.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
                back.setPadding(dp(6), dp(6), dp(6), dp(6));
                back.setBackground(ripple(SURFACE_CARD, RIPPLE_DARK, 999));
                MochiUi.attachSpringPress(back);
                back.setOnClickListener(v -> onBack.run());
                topBar.addView(back, new LinearLayout.LayoutParams(dp(34), dp(34)));
            }
            TextView head = label(title, 18, titleColor, true);
            head.setSingleLine(true);
            head.setEllipsize(TextUtils.TruncateAt.END);
            if (centeredTitle) head.setGravity(Gravity.CENTER);
            head.setPadding(dp(2), 0, dp(centeredTitle ? 34 : 4), 0);
            topBar.addView(head, new LinearLayout.LayoutParams(0, -2, 1f));
            body.setPadding(dp(10), dp(4), dp(10), dp(24));
        }
        if (zoomFrame != null) zoomFrame.setZoomEnabled(nextPage == PAGE_COMIC);
        scroll.scrollTo(0, 0);
        if (nextPage != PAGE_READER && nextPage != PAGE_COMIC && nextPage != PAGE_DL_PICKER) {
            scroll.post(() -> MochiUi.playEntrance(body, getResources().getDisplayMetrics().density));
        }
    }

    private void addGap(float hDp) {
        body.addView(new View(this), new LinearLayout.LayoutParams(-1, dp(hDp)));
    }

    private TextView addNote(String text) {
        TextView tv = label(text, 12.5f, TEXT_MUTED, false);
        tv.setLineSpacing(0f, 1.25f);
        tv.setPadding(dp(10), dp(2), dp(10), dp(6));
        body.addView(tv, new LinearLayout.LayoutParams(-1, -2));
        return tv;
    }

    private void addSection(String text) {
        TextView tv = label(text, 12.5f, TEXT_MUTED, false);
        tv.setPadding(dp(12), dp(10), dp(12), dp(4));
        body.addView(tv, new LinearLayout.LayoutParams(-1, -2));
    }

    private LinearLayout addHeroCard(String tag, String bookTitle, String chapterLine, Runnable onClick) {
        return addHeroCard(tag, bookTitle, chapterLine, "", onClick);
    }

    private LinearLayout addHeroCard(String tag, String bookTitle, String chapterLine, String coverUrl, Runnable onClick) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(14), dp(12), dp(14), dp(12));
        card.setBackground(ripple(SURFACE_CARD, RIPPLE_DARK, 28));

        FrameLayout cover = new FrameLayout(this);
        cover.setBackgroundResource(R.drawable.cover_default);
        TextView badge = label(bookTitle.isEmpty() ? "书" : bookTitle.substring(0, 1), 20, 0xFFF2E8FF, true);
        badge.setGravity(Gravity.CENTER);
        cover.addView(badge, new FrameLayout.LayoutParams(-1, -1));
        if (coverUrl != null && (coverUrl.startsWith("http://") || coverUrl.startsWith("https://"))) {
            bindCoverImage(cover, badge, coverUrl);
        }
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(dp(48), dp(52));
        clp.rightMargin = dp(12);
        card.addView(cover, clp);

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView tTag = label(tag, 12.5f, TEXT_MUTED, false);
        tTag.setSingleLine(true);
        texts.addView(tTag);
        TextView tTitle = label(bookTitle, 16, TEXT_WHITE, true);
        tTitle.setSingleLine(true);
        tTitle.setEllipsize(TextUtils.TruncateAt.END);
        tTitle.setPadding(0, dp(1), 0, dp(1));
        texts.addView(tTitle);
        TextView tCh = label(chapterLine, 12.5f, TEXT_MUTED, false);
        tCh.setSingleLine(true);
        tCh.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(tCh);

        card.addView(texts, new LinearLayout.LayoutParams(0, -2, 1f));
        if (onClick != null) {
            MochiUi.attachSpringPress(card);
            card.setOnClickListener(v -> onClick.run());
        }

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(9);
        body.addView(card, lp);
        return card;
    }

    private void bindCoverImage(FrameLayout cover, TextView fallbackBadge, String urlStr) {
        Bitmap cached = coverCache.get(urlStr);
        if (cached != null && !cached.isRecycled()) {
            applyCoverBitmap(cover, fallbackBadge, cached);
            return;
        }
        cover.setTag(urlStr);
        io.execute(() -> {
            Bitmap bmp = null;
            try {
                HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
                conn.setConnectTimeout(8000);
                conn.setReadTimeout(12000);
                conn.setRequestProperty("User-Agent", "Mozilla/5.0");
                try (InputStream in = conn.getInputStream();
                     ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
                    byte[] buf = new byte[4096];
                    int n;
                    while ((n = in.read(buf)) != -1) bos.write(buf, 0, n);
                    byte[] bytes = bos.toByteArray();
                    BitmapFactory.Options opt = new BitmapFactory.Options();
                    opt.inJustDecodeBounds = true;
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.length, opt);
                    int sample = 1;
                    while (opt.outWidth / sample > 180) sample *= 2;
                    opt.inJustDecodeBounds = false;
                    opt.inSampleSize = sample;
                    bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.length, opt);
                }
            } catch (Throwable ignored) {}
            if (bmp == null) return;
            coverCache.put(urlStr, bmp);
            final Bitmap finalBmp = bmp;
            main.post(() -> {
                if (urlStr.equals(cover.getTag()) && !isFinishing()) {
                    applyCoverBitmap(cover, fallbackBadge, finalBmp);
                }
            });
        });
    }

    private void applyCoverBitmap(FrameLayout cover, TextView fallbackBadge, Bitmap bmp) {
        fallbackBadge.setVisibility(View.GONE);
        ImageView iv = new ImageView(this);
        iv.setImageBitmap(bmp);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        cover.setClipToOutline(true);
        cover.addView(iv, new FrameLayout.LayoutParams(-1, -1));
    }

    private LinearLayout addIconMenuRow(int iconRes, String title, String subtitle, Runnable onClick) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(18), dp(14), dp(18), dp(14));
        row.setBackground(ripple(SURFACE_CARD, RIPPLE_DARK, 30));

        FrameLayout iconWrap = new FrameLayout(this);
        iconWrap.setBackground(MochiUi.glassSurface(0xFF392E4B, 0xFF282035, 0x45DFCCFF, 0x10DFCCFF, dp(12), dp(0.8f)));
        ImageView iv = new ImageView(this);
        iv.setImageResource(iconRes);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        FrameLayout.LayoutParams ivlp = new FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER);
        iconWrap.addView(iv, ivlp);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(34), dp(34));
        ilp.rightMargin = dp(12);
        row.addView(iconWrap, ilp);

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView t = label(title, 15.5f, TEXT_WHITE, true);
        t.setSingleLine(true);
        texts.addView(t);
        if (subtitle != null && !subtitle.isEmpty()) {
            TextView s = label(subtitle, 12, TEXT_MUTED, false);
            s.setSingleLine(true);
            s.setEllipsize(TextUtils.TruncateAt.END);
            texts.addView(s);
        }
        row.addView(texts, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView chev = label("›", 20, 0x88DFCCFF, false);
        chev.setPadding(dp(6), 0, 0, dp(2));
        row.addView(chev, new LinearLayout.LayoutParams(-2, -2));
        MochiUi.attachSpringPress(row);
        row.setOnClickListener(v -> onClick.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(9);
        body.addView(row, lp);
        return row;
    }

    private TextView addPillButton(String text, boolean primary, Runnable onClick) {
        TextView b = label(text, 15.5f, primary ? ACCENT_DARK_TEXT : TEXT_WHITE, true);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(12), dp(12), dp(12), dp(12));
        b.setBackground(ripple(primary ? ACCENT : SURFACE_CARD, primary ? RIPPLE_LIGHT : RIPPLE_DARK, 999));
        MochiUi.attachSpringPress(b);
        b.setOnClickListener(v -> onClick.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(8);
        body.addView(b, lp);
        return b;
    }

    private void addPair(String left, Runnable onLeft, String right, Runnable onRight) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        TextView l = label(left, 14, TEXT_WHITE, true);
        l.setGravity(Gravity.CENTER);
        l.setPadding(dp(8), dp(11), dp(8), dp(11));
        l.setBackground(ripple(SURFACE_CARD, RIPPLE_DARK, 999));
        MochiUi.attachSpringPress(l);
        l.setOnClickListener(v -> onLeft.run());
        LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(0, -2, 1f);
        ll.rightMargin = dp(5);
        row.addView(l, ll);

        TextView r = label(right, 14, TEXT_WHITE, true);
        r.setGravity(Gravity.CENTER);
        r.setPadding(dp(8), dp(11), dp(8), dp(11));
        r.setBackground(ripple(SURFACE_CARD, RIPPLE_DARK, 999));
        MochiUi.attachSpringPress(r);
        r.setOnClickListener(v -> onRight.run());
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(0, -2, 1f);
        rl.leftMargin = dp(5);
        row.addView(r, rl);

        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(-1, -2);
        rowLp.bottomMargin = dp(8);
        body.addView(row, rowLp);
    }

    private LinearLayout addCard(String title, String subtitle, boolean highlight, Runnable onClick) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(12), dp(16), dp(12));
        card.setBackground(ripple(highlight ? SURFACE_CARD_ACTIVE : SURFACE_CARD, RIPPLE_DARK, 24));
        MochiUi.attachSpringPress(card);
        TextView t = label(title, 15, TEXT_WHITE, true);
        t.setLineSpacing(0f, 1.15f);
        card.addView(t, new LinearLayout.LayoutParams(-1, -2));
        if (subtitle != null && !subtitle.isEmpty()) {
            TextView s = label(subtitle, 12.2f, highlight ? 0xFFD9CBEF : TEXT_MUTED, false);
            s.setPadding(0, dp(3), 0, 0);
            s.setLineSpacing(0f, 1.18f);
            card.addView(s, new LinearLayout.LayoutParams(-1, -2));
        }
        if (onClick != null) card.setOnClickListener(v -> onClick.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(8);
        body.addView(card, lp);
        return card;
    }

    private <T> void runTask(String title, Runnable onCancel, Callable<T> work, Consumer<T> onDone) {
        final int seq = ++requestSeq;
        initPage(PAGE_LOADING, title, () -> {
            requestSeq++;
            onCancel.run();
        }, false);
        ProgressBar pb = new ProgressBar(this);
        pb.setIndeterminate(true);
        pb.setIndeterminateTintList(ColorStateList.valueOf(ACCENT));
        LinearLayout.LayoutParams pblp = new LinearLayout.LayoutParams(dp(40), dp(40));
        pblp.gravity = Gravity.CENTER_HORIZONTAL;
        pblp.topMargin = dp(36);
        pblp.bottomMargin = dp(12);
        body.addView(pb, pblp);
        loadingNoteView = addNote("请稍候，正在加载内容…");

        io.execute(() -> {
            try {
                T result = work.call();
                main.post(() -> {
                    if (seq != requestSeq || isFinishing()) return;
                    onDone.accept(result);
                });
            } catch (Throwable e) {
                android.util.Log.w("PurpleRead", "task failed: " + title + " -> " + e.toString(), e);
                String msg = e.getMessage();
                if (msg == null || msg.trim().isEmpty()) msg = "网络或接口异常，请稍后重试。";
                final String finalMsg = msg;
                main.post(() -> {
                    if (seq != requestSeq || isFinishing()) return;
                    initPage(PAGE_LOADING, "提示", onCancel, false);
                    addCard("加载失败", finalMsg, false, onCancel);
                    addPillButton("返回", true, onCancel);
                });
            }
        });
    }

    private interface Consumer<T> {
        void accept(T value);
    }

    private final class TtsUiListener implements SpeechPlayer.Listener {
        @Override
        public void onStateChanged(boolean playing, String status, int paragraphIndex, String preview) {
            lastTtsStatus = status;
            lastTtsPreview = preview;
            if (ttsPageStatus != null) ttsPageStatus.setText(status);
            if (ttsPagePreview != null && !preview.isEmpty()) ttsPagePreview.setText(preview);
            if (ttsPlayBtn != null) ttsPlayBtn.setText(playing ? "暂停系统朗读" : "系统 TTS 朗读");
        }

        @Override
        public void onChapterFinished() {
            if (page == PAGE_READER && currentBook != null && chapterIdx + 1 < catalog.size()) {
                openChapter(chapterIdx + 1, true);
            }
        }
    }

    private final class AudioUiListener implements AudioEngine.Listener {
        @Override
        public void onAudioState(boolean playing, String status, int posMs, int durMs) {
            lastAudioStatus = status;
            if (audioStatusView != null) audioStatusView.setText(status);
            if (audioSeek != null && !userSeeking && durMs > 0) {
                audioSeek.setMax(durMs);
                audioSeek.setProgress(posMs);
            }
            if (audioTimeView != null && durMs > 0) {
                audioTimeView.setText(fmtMs(posMs) + " / " + fmtMs(durMs));
            }
            if (audioPlayBtn != null) {
                audioPlayBtn.setText(playing ? "暂停播放" : (durMs > 0 ? "继续播放" : "番茄官方朗读"));
            }
        }

        @Override
        public void onTrackEnded() {
            if (currentBook != null && !currentBook.isComic && chapterIdx + 1 < catalog.size()) {
                chapterIdx++;
                saveProgress(currentBook, chapterIdx, catalog.get(chapterIdx).title);
                playOfficialAudio(false);
            }
        }
    }

    // ---------- Progress & History Persistence ----------

    private void saveProgress(Models.BookItem book, int idx, String chapterTitle) {
        SharedPreferences.Editor ed = prefs.edit()
            .putString("last_src", book.sourceId)
            .putString("last_id", book.id)
            .putString("last_title", book.title)
            .putString("last_sub", book.subtitle)
            .putBoolean("last_comic", book.isComic)
            .putInt("last_idx", idx)
            .putString("last_ch", chapterTitle)
            .putInt("book_idx_" + book.sourceId + "_" + book.id, idx);
        try {
            JSONArray oldArr = new JSONArray(prefs.getString("history_json", "[]"));
            JSONArray newArr = new JSONArray();
            JSONObject cur = new JSONObject();
            cur.put("src", book.sourceId);
            cur.put("id", book.id);
            cur.put("title", book.title);
            cur.put("sub", book.subtitle);
            cur.put("comic", book.isComic);
            cur.put("idx", idx);
            cur.put("ch", chapterTitle);
            newArr.put(cur);
            for (int i = 0; i < oldArr.length() && newArr.length() < 20; i++) {
                JSONObject o = oldArr.optJSONObject(i);
                if (o == null) continue;
                if (book.sourceId.equals(o.optString("src")) && book.id.equals(o.optString("id"))) continue;
                newArr.put(o);
            }
            ed.putString("history_json", newArr.toString());
        } catch (Throwable ignored) {}
        ed.apply();
    }

    private int savedBookIdx(Models.BookItem book) {
        return prefs.getInt("book_idx_" + book.sourceId + "_" + book.id, 0);
    }

    private List<Models.ChapterItem> fetchCatalogSmart(Models.BookItem book) throws Exception {
        if ("local".equals(book.sourceId)) return store.localCatalog(book.id);
        return SourceClient.catalog(this, book);
    }

    private String fetchNovelSmart(Models.BookItem book, Models.ChapterItem ch) throws Exception {
        String cached = store.readCachedChapter(book.sourceId, book.id, ch.id);
        if (cached != null && !cached.trim().isEmpty()) return cached;
        String text = SourceClient.novelContent(this, book, ch);
        store.saveBookTitleForCache(book.sourceId, book.id, book.title);
        store.writeCachedChapter(book.sourceId, book.id, ch.id, text);
        return text;
    }

    // ---------- Screens ----------

    private void showHome() {
        initPage(PAGE_HOME, "紫阅阅读", null, true);

        String lastId = prefs.getString("last_id", "");
        if (lastId.isEmpty() || Models.SRC_CLASSIC.equals(prefs.getString("last_src", ""))) {
            addHeroCard("开始阅读", "去发现找书", "按书源独立推荐与搜索", this::showDiscover);
        } else {
            String lSrc = prefs.getString("last_src", Models.SRC_FQ_NOVEL);
            String lTitle = prefs.getString("last_title", "继续阅读");
            String lSub = prefs.getString("last_sub", "");
            boolean lComic = prefs.getBoolean("last_comic", false);
            String lCh = prefs.getString("last_ch", "继续上次进度");
            Models.BookItem heroBook = new Models.BookItem(lSrc, lastId, lTitle, lSub, lComic);
            addHeroCard("继续阅读", heroBook.title, lCh, () -> loadCatalog(heroBook, this::showHome, true, false));
            if (!lComic) {
                addHeroCard("继续听书", heroBook.title, lCh, () -> loadCatalog(heroBook, this::showHome, true, true));
            }
        }

        addIconMenuRow(R.drawable.ic_resource, "资源", null, this::showResources);
        addIconMenuRow(R.drawable.ic_discover, "发现", null, this::showDiscover);
        addIconMenuRow(R.drawable.ic_comic, "漫画", null, () -> {
            currentSource = sources.get(1);
            showSearch();
        });
        addIconMenuRow(R.drawable.ic_search, "搜索小说", null, () -> {
            currentSource = sources.get(0);
            showSearch();
        });
        addIconMenuRow(R.drawable.ic_history, "阅读历史", null, this::showHistory);
        addIconMenuRow(R.drawable.ic_settings, "设置", null, this::showSettings);
    }

    private void showResources() {
        initPage(PAGE_RESOURCES, "资源", this::showHome, true);
        addIconMenuRow(R.drawable.ic_resource, "导入本地 TXT", "自动识别章节拆分入书架", this::showImportTxt);
        addIconMenuRow(R.drawable.ic_listen, "下载管理", "小说缓存 / 漫画离线 / 音频", this::showDownloadManager);

        List<Models.BookItem> shelf = store.shelf();
        if (!shelf.isEmpty()) {
            addSection("我的书架 · " + shelf.size() + " 本");
            for (Models.BookItem b : shelf) {
                if (Models.SRC_CLASSIC.equals(b.sourceId)) continue;
                int cached = store.cachedChapterCount(b.sourceId, b.id);
                String tag = b.isComic ? "漫画" : (cached > 0 ? "已缓存 " + cached + " 章" : sourceNameById(b.sourceId));
                addHeroCard(tag, b.title, b.subtitle.isEmpty() ? "点击查看详情" : b.subtitle, () -> openBookDetail(b, this::showResources));
            }
        } else {
            addCard("书架还是空的", "去「发现」或「搜索」添加喜欢的小说和漫画", false, this::showDiscover);
        }
    }

    private void showImportTxt() {
        initPage(PAGE_IMPORT, "导入本地 TXT", this::showResources, false);
        List<File> found = new ArrayList<>();
        File dl = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
        File appBooks = getExternalFilesDir("books");
        scanTxt(dl, found);
        scanTxt(appBooks, found);

        if (found.isEmpty()) {
            addCard("未扫描到 TXT 文件",
                "请将 .txt 放入手表 Download 或\nAndroid/data/com.gemini.purplereader/files/books", false, this::showResources);
            return;
        }
        addNote("发现 " + found.size() + " 个 TXT 文件，点击自动分章导入");
        for (File f : found) {
            addCard(f.getName(), (f.length() / 1024) + " KB", false, () ->
                runTask("正在导入分章", this::showImportTxt, () -> store.importTxtFile(f),
                    book -> openBookDetail(book, this::showResources)));
        }
    }

    private void scanTxt(File dir, List<File> out) {
        if (dir == null || !dir.isDirectory()) return;
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File f : files) {
            if (f.isFile() && f.getName().toLowerCase(Locale.US).endsWith(".txt") && f.length() > 10) {
                out.add(f);
            }
        }
    }

    private void showDiscover() {
        initPage(PAGE_DISCOVER, "发现", this::showHome, true);

        addTabPair("小说", !discoverTabComic, () -> {
            discoverTabComic = false;
            discoverCategory = "全部推荐";
            showDiscover();
        }, "漫画", discoverTabComic, () -> {
            discoverTabComic = true;
            discoverCategory = "全部推荐";
            showDiscover();
        });

        addCategoryBar(discoverTabComic
            ? new String[]{"全部推荐", "热血", "玄幻", "冒险", "恋爱", "校园", "悬疑", "搞笑"}
            : new String[]{"全部推荐", "玄幻", "都市", "仙侠", "悬疑", "科幻", "历史", "言情"});

        discoverStatusView = label("", 11.5f, TEXT_MUTED, false);
        discoverStatusView.setGravity(Gravity.CENTER);
        discoverStatusView.setPadding(0, dp(2), 0, dp(6));
        body.addView(discoverStatusView, new LinearLayout.LayoutParams(-1, -2));

        discoverContentBox = new LinearLayout(this);
        discoverContentBox.setOrientation(LinearLayout.VERTICAL);
        body.addView(discoverContentBox, new LinearLayout.LayoutParams(-1, -2));

        String cacheKey = (discoverTabComic ? "c:" : "n:") + discoverCategory;
        Map<String, List<Models.BookItem>> cache = discoverTabComic ? discoverComicCache : discoverNovelCache;
        if (cache.isEmpty() || !cacheKey.equals(lastDiscoverKey)) {
            lastDiscoverKey = cacheKey;
            startDiscoverAutoFetch(discoverTabComic);
        } else {
            discoverStatusView.setText(discoverCategory + " · 已加载 " + cache.size() + " 个书源");
            renderDiscoverCache(cache);
        }
    }

    private String lastDiscoverKey = "";

    private void addCategoryBar(String[] cats) {
        HorizontalScrollView hsv = new HorizontalScrollView(this);
        hsv.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, dp(2), 0, dp(4));
        for (String cat : cats) {
            boolean active = cat.equals(discoverCategory);
            TextView chip = label(cat, 12, active ? ACCENT_DARK_TEXT : TEXT_WHITE, active);
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(dp(11), dp(6), dp(11), dp(6));
            chip.setBackground(ripple(active ? ACCENT : SURFACE_CARD, active ? RIPPLE_LIGHT : RIPPLE_DARK, 999));
            chip.setOnClickListener(v -> {
                if (cat.equals(discoverCategory)) return;
                discoverCategory = cat;
                Map<String, List<Models.BookItem>> c = discoverTabComic ? discoverComicCache : discoverNovelCache;
                c.clear();
                showDiscover();
            });
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-2, -2);
            clp.rightMargin = dp(6);
            row.addView(chip, clp);
        }
        hsv.addView(row);
        body.addView(hsv, new LinearLayout.LayoutParams(-1, -2));
    }

    private void startDiscoverAutoFetch(boolean isComic) {
        final int seq = ++discoverFetchSeq;
        final Map<String, List<Models.BookItem>> cache = isComic ? discoverComicCache : discoverNovelCache;
        cache.clear();
        discoverFailedSources.clear();
        discoverLoading = true;

        List<BookSourceManager.ManagedSource> targets = new ArrayList<>();
        for (BookSourceManager.ManagedSource s : sourceManager.allSources()) {
            if (s.isComic != isComic) continue;
            if (!sourceManager.isEnabled(s.id)) continue;
            if (Models.SRC_CLASSIC.equals(s.id)) continue;
            targets.add(s);
        }

        if (discoverStatusView != null) {
            discoverStatusView.setText("正在抓取 " + targets.size() + " 个" + (isComic ? "漫画" : "小说") + "书源…");
        }
        if (discoverContentBox != null) discoverContentBox.removeAllViews();

        final java.util.concurrent.atomic.AtomicInteger remaining = new java.util.concurrent.atomic.AtomicInteger(targets.size());
        if (targets.isEmpty()) {
            discoverLoading = false;
            if (discoverStatusView != null) discoverStatusView.setText("暂无已启用的书源");
            return;
        }

        for (BookSourceManager.ManagedSource src : targets) {
            io.execute(() -> {
                Models.SearchResult res = null;
                try {
                    boolean allMode = "全部推荐".equals(discoverCategory);
                    String catKw = allMode ? (isComic ? "热血" : "玄幻") : discoverCategory;
                    if (Models.SRC_FQ_NOVEL.equals(src.id)) {
                        res = allMode
                            ? SourceClient.homepageRecommend(this, false, 0)
                            : SourceClient.search(this, new Models.SourceItem(src.id, src.name, src.desc, false), catKw, 0);
                    } else if (Models.SRC_FQ_MANGA.equals(src.id)) {
                        res = allMode
                            ? SourceClient.homepageRecommend(this, true, 0)
                            : SourceClient.search(this, new Models.SourceItem(src.id, src.name, src.desc, true), catKw, 0);
                    } else if (BookSourceManager.KIND_LEGADO.equals(src.kind)) {
                        res = LegadoEngine.search(src, catKw, 1);
                    } else if (allMode) {
                        res = JsSourceEngine.recommendSource(this, src);
                    } else if (BookSourceManager.KIND_MYACG.equals(src.kind)) {
                        res = JsSourceEngine.findMyAcg(this, src, catKw);
                        if (res.items.isEmpty()) {
                            res = JsSourceEngine.searchMyAcg(this, src, catKw);
                        }
                    } else {
                        res = JsSourceEngine.recommendSource(this, src);
                    }
                } catch (Throwable e) {
                    android.util.Log.w("PurpleRead", "discover skip " + src.name + ": " + e.getMessage());
                }
                final List<Models.BookItem> items = (res != null && !res.items.isEmpty())
                    ? new ArrayList<>(res.items.subList(0, Math.min(6, res.items.size())))
                    : null;
                final int left = remaining.decrementAndGet();
                main.post(() -> {
                    if (seq != discoverFetchSeq || page != PAGE_DISCOVER || discoverTabComic != isComic || isFinishing()) {
                        return;
                    }
                    if (items != null) {
                        cache.put(src.name, items);
                    } else {
                        discoverFailedSources.add(src.name);
                    }
                    renderDiscoverCache(cache);
                    if (discoverStatusView != null) {
                        if (left > 0) {
                            discoverStatusView.setText("已返回 " + cache.size() + " 个书源 · 剩余 " + left + " 个…");
                        } else {
                            discoverLoading = false;
                            discoverStatusView.setText("已加载 " + cache.size() + " 个可用书源");
                        }
                    }
                });
            });
        }
    }

    private void renderDiscoverCache(Map<String, List<Models.BookItem>> cache) {
        if (discoverContentBox == null) return;
        discoverContentBox.removeAllViews();

        for (Map.Entry<String, List<Models.BookItem>> entry : cache.entrySet()) {
            // Crisp section pill header with lavender dot
            TextView sec = label("●  " + entry.getKey(), 12.5f, ACCENT, true);
            sec.setPadding(dp(10), dp(8), dp(10), dp(5));
            discoverContentBox.addView(sec, new LinearLayout.LayoutParams(-1, -2));

            for (Models.BookItem b : entry.getValue()) {
                LinearLayout card = makeDiscoverBookCard(b);
                discoverContentBox.addView(card);
            }
        }

        if (!discoverLoading && !discoverFailedSources.isEmpty()) {
            TextView skipNote = label("未响应/失效书源：" + TextUtils.join("、", discoverFailedSources), 11, TEXT_DIM, false);
            skipNote.setPadding(dp(10), dp(10), dp(10), dp(4));
            skipNote.setLineSpacing(0f, 1.25f);
            discoverContentBox.addView(skipNote, new LinearLayout.LayoutParams(-1, -2));
        }

        if (!discoverLoading) {
            TextView refresh = label("重新抓取", 13.5f, ACCENT_DARK_TEXT, true);
            refresh.setGravity(Gravity.CENTER);
            refresh.setPadding(dp(12), dp(10), dp(12), dp(10));
            refresh.setBackground(ripple(ACCENT, RIPPLE_LIGHT, 999));
            refresh.setOnClickListener(v -> startDiscoverAutoFetch(discoverTabComic));
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2);
            rlp.topMargin = dp(10);
            rlp.bottomMargin = dp(6);
            discoverContentBox.addView(refresh, rlp);
        }
    }

    /** Clean portrait-cover card tailored for Wear OS discovery feed */
    private LinearLayout makeDiscoverBookCard(Models.BookItem b) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(10), dp(9), dp(12), dp(9));
        card.setBackground(ripple(SURFACE_CARD, RIPPLE_DARK, 22));

        FrameLayout cover = new FrameLayout(this);
        cover.setBackgroundResource(R.drawable.cover_default);
        TextView badge = label(b.title.isEmpty() ? "书" : b.title.substring(0, 1), 18, 0xFFF2E8FF, true);
        badge.setGravity(Gravity.CENTER);
        cover.addView(badge, new FrameLayout.LayoutParams(-1, -1));
        if (b.coverUrl != null && (b.coverUrl.startsWith("http://") || b.coverUrl.startsWith("https://"))) {
            bindCoverImage(cover, badge, b.coverUrl);
        }
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(dp(42), dp(54));
        clp.rightMargin = dp(10);
        card.addView(cover, clp);

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);

        TextView tTitle = label(b.title, 14.5f, TEXT_WHITE, true);
        tTitle.setMaxLines(2);
        tTitle.setEllipsize(TextUtils.TruncateAt.END);
        tTitle.setLineSpacing(0f, 1.12f);
        texts.addView(tTitle);

        if (b.subtitle != null && !b.subtitle.trim().isEmpty()) {
            TextView tSub = label(b.subtitle.replace('\n', ' '), 11.5f, TEXT_MUTED, false);
            tSub.setSingleLine(true);
            tSub.setEllipsize(TextUtils.TruncateAt.END);
            tSub.setPadding(0, dp(3), 0, 0);
            texts.addView(tSub);
        }

        card.addView(texts, new LinearLayout.LayoutParams(0, -2, 1f));
        card.setOnClickListener(v -> openBookDetail(b, this::showDiscover));

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(7);
        card.setLayoutParams(lp);
        return card;
    }

    private void addTabPair(String left, boolean leftActive, Runnable onLeft,
                            String right, boolean rightActive, Runnable onRight) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        TextView l = label(left, 13.5f, leftActive ? ACCENT_DARK_TEXT : TEXT_WHITE, true);
        l.setGravity(Gravity.CENTER);
        l.setPadding(dp(8), dp(10), dp(8), dp(10));
        l.setBackground(ripple(leftActive ? ACCENT : SURFACE_CARD, leftActive ? RIPPLE_LIGHT : RIPPLE_DARK, 999));
        l.setOnClickListener(v -> onLeft.run());
        LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(0, -2, 1f);
        ll.rightMargin = dp(4);
        row.addView(l, ll);

        TextView r = label(right, 13.5f, rightActive ? ACCENT_DARK_TEXT : TEXT_WHITE, true);
        r.setGravity(Gravity.CENTER);
        r.setPadding(dp(8), dp(10), dp(8), dp(10));
        r.setBackground(ripple(rightActive ? ACCENT : SURFACE_CARD, rightActive ? RIPPLE_LIGHT : RIPPLE_DARK, 999));
        r.setOnClickListener(v -> onRight.run());
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(0, -2, 1f);
        rl.leftMargin = dp(4);
        row.addView(r, rl);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(8);
        body.addView(row, lp);
    }

    private void showHistory() {
        initPage(PAGE_HISTORY, "阅读历史", this::showHome, true);
        try {
            JSONArray arr = new JSONArray(prefs.getString("history_json", "[]"));
            if (arr.length() == 0) {
                addCard("暂无阅读记录", "打开任意小说或漫画后会自动记录", false, this::showDiscover);
                return;
            }
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                Models.BookItem b = new Models.BookItem(
                    o.optString("src", Models.SRC_FQ_NOVEL),
                    o.optString("id", ""),
                    o.optString("title", "未命名"),
                    o.optString("sub", ""),
                    o.optBoolean("comic", false)
                );
                String ch = o.optString("ch", "第 " + (o.optInt("idx", 0) + 1) + (b.isComic ? " 话" : " 章"));
                addHeroCard(b.isComic ? "漫画" : sourceNameById(b.sourceId), b.title, ch,
                    () -> loadCatalog(b, this::showHistory, true, false));
            }
        } catch (Throwable e) {
            addCard("暂无阅读记录", null, false, this::showHome);
        }
    }

    private void showSources() {
        initPage(PAGE_SOURCES, sourceTabComic ? "漫画书源" : "小说书源", this::showDiscover, true);

        // Clean separation: 小说书源 | 漫画书源
        addTabPair("小说书源", !sourceTabComic, () -> {
            sourceTabComic = false;
            showSources();
        }, "漫画书源", sourceTabComic, () -> {
            sourceTabComic = true;
            showSources();
        });

        List<BookSourceManager.ManagedSource> all = sourceManager.allSources();
        if (!sourceTabComic) {
            addPair("导入本地JSON", this::showImportLegadoFile, "URL订阅导入", this::showImportLegadoUrl);

            addSection("核心小说书源");
            for (BookSourceManager.ManagedSource s : all) {
                if (!BookSourceManager.KIND_BUILTIN.equals(s.kind) || s.isComic) continue;
                addCard(s.name, s.desc, s.id.equals(currentSource.id), () -> {
                    currentSource = new Models.SourceItem(s.id, s.name, s.desc, false);
                    showSearch();
                });
            }

            List<BookSourceManager.ManagedSource> legados = sourceManager.legadoSources();
            addSection("Legado 小说书源 · " + legados.size());
            if (legados.isEmpty()) {
                addNote("尚未导入 Legado JSON 书源，可点上方按钮导入。");
            } else {
                for (BookSourceManager.ManagedSource s : legados) {
                    LinearLayout c = addCard(s.name, s.desc + "\n点击使用 · 长按删除", s.id.equals(currentSource.id), () -> {
                        currentSource = new Models.SourceItem(s.id, s.name, s.desc, false);
                        showSearch();
                    });
                    c.setOnLongClickListener(v -> {
                        sourceManager.deleteLegado(s.id);
                        Toast.makeText(this, "已删除：" + s.name, Toast.LENGTH_SHORT).show();
                        showSources();
                        return true;
                    });
                }
            }

            addSection("MyACG 小说书源（8 个 JS）");
            for (BookSourceManager.ManagedSource s : all) {
                if (!BookSourceManager.KIND_MYACG.equals(s.kind) || s.isComic) continue;
                boolean en = sourceManager.isEnabled(s.id);
                addCard(s.name, s.desc + "\n" + s.baseUrl + "\n点击搜索", en, () -> {
                    currentSource = new Models.SourceItem(s.id, s.name, s.desc, false);
                    showSearch();
                });
            }
        } else {
            addSection("核心漫画书源");
            for (BookSourceManager.ManagedSource s : all) {
                if (!BookSourceManager.KIND_BUILTIN.equals(s.kind) || !s.isComic) continue;
                addCard(s.name, s.desc, s.id.equals(currentSource.id), () -> {
                    currentSource = new Models.SourceItem(s.id, s.name, s.desc, true);
                    showSearch();
                });
            }

            addSection("MyACG 漫画书源（3 个 JS）");
            for (BookSourceManager.ManagedSource s : all) {
                if (!BookSourceManager.KIND_MYACG.equals(s.kind) || !s.isComic) continue;
                boolean en = sourceManager.isEnabled(s.id);
                addCard(s.name, s.desc + "\n" + s.baseUrl + "\n点击搜索", en, () -> {
                    currentSource = new Models.SourceItem(s.id, s.name, s.desc, true);
                    showSearch();
                });
            }

            addSection("Venera 漫画书源（2 个 JS）");
            for (BookSourceManager.ManagedSource s : all) {
                if (!BookSourceManager.KIND_VENERA.equals(s.kind)) continue;
                boolean en = sourceManager.isEnabled(s.id);
                addCard(s.name, s.desc + "\n点击搜索", en, () -> {
                    currentSource = new Models.SourceItem(s.id, s.name, s.desc, true);
                    showSearch();
                });
            }
        }
    }

    private void showImportLegadoFile() {
        initPage(PAGE_SOURCES, "导入 Legado JSON", this::showSources, false);
        List<File> found = new ArrayList<>();
        scanJson(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), found);
        scanJson(getExternalFilesDir("books"), found);
        if (found.isEmpty()) {
            addCard("未找到 .json 书源文件",
                "请将 Legado 书源 .json 放入手表 Download 或\nAndroid/data/com.gemini.purplereader/files/books", false, this::showSources);
            return;
        }
        for (File f : found) {
            addCard(f.getName(), (f.length() / 1024) + " KB", false, () ->
                runTask("正在导入书源", this::showSources, () -> sourceManager.importLegadoFromFile(f), added -> {
                    Toast.makeText(this, "成功导入 " + added + " 个书源", Toast.LENGTH_SHORT).show();
                    showSources();
                }));
        }
    }

    private void scanJson(File dir, List<File> out) {
        if (dir == null || !dir.isDirectory()) return;
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File f : files) {
            if (f.isFile() && f.getName().toLowerCase(Locale.US).endsWith(".json") && f.length() > 10) {
                out.add(f);
            }
        }
    }

    private void showImportLegadoUrl() {
        initPage(PAGE_SOURCES, "URL 订阅导入", this::showSources, false);
        addNote("输入 Legado JSON 书源订阅链接（HTTPS/HTTP）");
        EditText box = new EditText(this);
        box.setHint("https://.../source.json");
        box.setHintTextColor(TEXT_MUTED);
        box.setTextColor(TEXT_WHITE);
        box.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp(14));
        box.setSingleLine(true);
        box.setBackgroundTintList(ColorStateList.valueOf(TEXT_WHITE));
        body.addView(box, new LinearLayout.LayoutParams(-1, -2));
        addGap(8);
        addPillButton("导入订阅", true, () -> {
            String u = box.getText().toString().trim();
            if (!u.startsWith("http://") && !u.startsWith("https://")) {
                Toast.makeText(this, "请输入有效的 http/https 链接", Toast.LENGTH_SHORT).show();
                return;
            }
            runTask("拉取书源订阅", this::showSources, () -> sourceManager.importLegadoFromUrl(u), added -> {
                Toast.makeText(this, "成功导入 " + added + " 个书源", Toast.LENGTH_SHORT).show();
                showSources();
            });
        });
    }

    private void showSearch() {
        initPage(PAGE_SEARCH, currentSource.name, this::showHome, false);

        EditText box = new EditText(this);
        box.setHint(currentSource.isComic ? "漫画名或作者" : "小说名或作者");
        box.setHintTextColor(TEXT_MUTED);
        box.setTextColor(TEXT_WHITE);
        box.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp(15.5f));
        box.setSingleLine(true);
        box.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        box.setBackgroundTintList(ColorStateList.valueOf(TEXT_WHITE));
        box.setText(keyword);
        box.setSelection(keyword.length());
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-1, -2);
        blp.leftMargin = dp(4);
        blp.rightMargin = dp(4);
        blp.topMargin = dp(4);
        blp.bottomMargin = dp(10);
        body.addView(box, blp);

        Runnable submit = () -> {
            String q = box.getText().toString().trim();
            if (q.isEmpty()) q = currentSource.isComic ? "镇魂街" : "西游记";
            keyword = q;
            InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null) imm.hideSoftInputFromWindow(box.getWindowToken(), 0);
            pageOffsets.clear();
            pageOffsets.add(0);
            doSearch(0);
        };
        box.setOnEditorActionListener((v, actionId, event) -> { submit.run(); return true; });

        addPillButton("搜索", true, submit);
        addSection("热门搜索");
        if (currentSource.isComic) {
            addCard("镇魂街", "漫画热门", false, () -> quickSearch("镇魂街"));
            addPair("斗破苍穹", () -> quickSearch("斗破苍穹"), "狐妖小红娘", () -> quickSearch("狐妖小红娘"));
        } else {
            addCard("反派：我的弟弟是天选之子", "家养了只肥兔", false, () -> quickSearch("反派：我的弟弟是天选之子"));
            addPair("西游记", () -> quickSearch("西游记"), "三国演义", () -> quickSearch("三国演义"));
        }
    }

    private void quickSearch(String q) {
        keyword = q;
        pageOffsets.clear();
        pageOffsets.add(0);
        doSearch(0);
    }

    private void doSearch(int pageIdx) {
        final int offset = (pageIdx >= 0 && pageIdx < pageOffsets.size()) ? pageOffsets.get(pageIdx) : 0;
        final Models.SourceItem src = currentSource;
        final String q = keyword;
        runTask("正在搜索", this::showSearch, () -> SourceClient.search(this, src, q, offset), res -> {
            searchBooks.clear();
            searchBooks.addAll(res.items);
            searchPageIdx = pageIdx;
            nextOffset = res.nextOffset;
            if (nextOffset > offset && pageOffsets.size() == pageIdx + 1) {
                pageOffsets.add(nextOffset);
            }
            showResults();
        });
    }

    private void showResults() {
        initPage(PAGE_RESULTS, "搜索结果", this::showSearch, false);
        addNote(currentSource.name + " · " + keyword);
        addPair("重搜", this::showSearch, "换书源", () -> {
            sourceTabComic = currentSource.isComic;
            showSources();
        });
        if (searchBooks.isEmpty()) {
            addCard("未找到匹配结果", "可更换关键词或切换书源", false, this::showSearch);
            return;
        }
        for (Models.BookItem b : searchBooks) {
            addHeroCard(b.isComic ? "漫画" : sourceNameById(b.sourceId), b.title,
                b.subtitle.isEmpty() ? "点击查看详情" : b.subtitle,
                b.coverUrl, () -> openBookDetail(b, this::showResults));
        }
        if (searchPageIdx > 0 && nextOffset > 0) {
            addPair("上一页", () -> doSearch(searchPageIdx - 1), "下一页", () -> doSearch(searchPageIdx + 1));
        } else if (nextOffset > 0) {
            addPillButton("下一页", true, () -> doSearch(searchPageIdx + 1));
        } else if (searchPageIdx > 0) {
            addPillButton("上一页", false, () -> doSearch(searchPageIdx - 1));
        }
    }

    // ---------- Book Detail Page (4-step flow matching H2Read) ----------

    private void openBookDetail(Models.BookItem book, Runnable onBack) {
        currentBook = book;
        runTask("读取详情", onBack, () -> new Object[]{
            SourceClient.bookIntro(this, book),
            fetchCatalogSmart(book)
        }, arr -> {
            currentIntro = (String) arr[0];
            @SuppressWarnings("unchecked")
            List<Models.ChapterItem> toc = (List<Models.ChapterItem>) arr[1];
            catalog.clear();
            catalog.addAll(toc);
            int saved = savedBookIdx(book);
            if (saved < 0 || saved >= catalog.size()) saved = 0;
            chapterIdx = saved;
            catalogStart = (saved / 15) * 15;
            showBookDetail(onBack);
        });
    }

    private void showBookDetail(Runnable onBack) {
        initPage(PAGE_DETAIL, "书籍详情", onBack, true);
        int cached = store.cachedChapterCount(currentBook.sourceId, currentBook.id);
        String meta = sourceNameById(currentBook.sourceId) + " · " + catalog.size() + (currentBook.isComic ? " 话" : " 章")
            + (cached > 0 ? " · 已缓存 " + cached : "");
        addHeroCard(currentBook.isComic ? "漫画" : "小说", currentBook.title, meta, currentBook.coverUrl, null);

        addPillButton(chapterIdx > 0 ? "继续阅读 · 第" + (chapterIdx + 1) + (currentBook.isComic ? "话" : "章") : "开始阅读",
            true, () -> openChapter(chapterIdx, false));

        boolean inShelf = store.isOnShelf(currentBook);
        addPair(inShelf ? "移出书架" : "加入书架", () -> {
            store.toggleShelf(currentBook);
            showBookDetail(onBack);
        }, "查看目录", this::showCatalog);

        if (!currentBook.isComic) {
            addPair("听书朗读", () -> {
                saveProgress(currentBook, chapterIdx, catalog.isEmpty() ? "" : catalog.get(chapterIdx).title);
                showTtsPanel();
            }, "自选下载", () -> showChapterDownloadPicker(false, () -> showBookDetail(onBack), true));
            addPair("下载整本", () -> batchCacheNovels(catalog.size()), "下载管理", this::showDownloadManager);
        } else {
            addPair("缓存本话", () -> batchCacheComics(1), "自选下载",
                () -> showChapterDownloadPicker(false, () -> showBookDetail(onBack), true));
        }

        addCard("简介", currentIntro, false, null);
    }

    private boolean isItemDownloaded(Models.BookItem bk, Models.ChapterItem ch, boolean isAudio) {
        if (isAudio) {
            File f = store.findDownloadedAudio(bk.id, ch.id);
            return f != null && f.length() > 1024 && !CencDecryptor.isEncryptedMp4(f);
        }
        return bk.isComic
            ? store.isComicChapterCached(bk.sourceId, bk.id, ch.id)
            : store.isChapterCached(bk.sourceId, bk.id, ch.id);
    }

    private void showChapterDownloadPicker(boolean isAudio, Runnable onBack, boolean resetSelection) {
        if (currentBook == null || catalog.isEmpty()) {
            Toast.makeText(this, "暂无可选章节", Toast.LENGTH_SHORT).show();
            return;
        }
        final Models.BookItem bk = currentBook;
        final String unit = (!isAudio && bk.isComic) ? "话" : "章";
        final int pageSize = 25;
        final int totalPages = Math.max(1, (catalog.size() + pageSize - 1) / pageSize);
        if (resetSelection) {
            dlSelected.clear();
            dlRangeStart = -1;
            dlPickerPage = Math.max(0, Math.min(totalPages - 1, chapterIdx / pageSize));
            if (chapterIdx >= 0 && chapterIdx < catalog.size()
                && !isItemDownloaded(bk, catalog.get(chapterIdx), isAudio)) {
                dlSelected.add(chapterIdx);
            }
        }
        if (dlPickerPage >= totalPages) dlPickerPage = totalPages - 1;
        if (dlPickerPage < 0) dlPickerPage = 0;

        String title = isAudio ? "选章下载音频" : (bk.isComic ? "选话下载漫画" : "选章下载小说");
        initPage(PAGE_DL_PICKER, title, onBack, true);

        addPillButton("开始下载（已选 " + dlSelected.size() + " " + unit + "）", true, () -> {
            if (dlSelected.isEmpty()) {
                Toast.makeText(this, "请先勾选要下载的" + unit + "节", Toast.LENGTH_SHORT).show();
                return;
            }
            startSelectedDownload(isAudio, onBack);
        });

        addPair("输入范围", () -> showRangeInputPage(bk, isAudio, unit, onBack),
            "选本页", () -> {
                int pFrom = dlPickerPage * pageSize;
                int pTo = Math.min(catalog.size(), pFrom + pageSize);
                int added = 0;
                for (int i = pFrom; i < pTo; i++) {
                    if (dlSelected.add(i)) added++;
                }
                showChapterDownloadPicker(isAudio, onBack, false);
                Toast.makeText(this, "已选本页 " + (pTo - pFrom) + " " + unit + (added == 0 ? "（全部已在选区）" : ""), Toast.LENGTH_SHORT).show();
            });

        // Quick range presets
        if (isAudio) {
            addPair("后3" + unit, () -> selectForwardRange(bk, true, 3, onBack),
                "后10" + unit, () -> selectForwardRange(bk, true, 10, onBack));
        } else if (bk.isComic) {
            addPair("后5" + unit, () -> selectForwardRange(bk, false, 5, onBack),
                "后20" + unit, () -> selectForwardRange(bk, false, 20, onBack));
        } else {
            addPair("后10" + unit, () -> selectForwardRange(bk, false, 10, onBack),
                "后50" + unit, () -> selectForwardRange(bk, false, 50, onBack));
        }
        addPair("全选未下", () -> {
            dlSelected.clear();
            for (int i = 0; i < catalog.size(); i++) {
                if (!isItemDownloaded(bk, catalog.get(i), isAudio)) dlSelected.add(i);
            }
            showChapterDownloadPicker(isAudio, onBack, false);
        }, "清空选择", () -> {
            dlSelected.clear();
            dlRangeStart = -1;
            showChapterDownloadPicker(isAudio, onBack, false);
        });

        addSection("第 " + (dlPickerPage + 1) + "/" + totalPages + " 页 · 共 " + catalog.size() + " " + unit);
        addNote(dlRangeStart >= 0
            ? ("起点：第 " + (dlRangeStart + 1) + " " + unit + "（再长按终点连选）")
            : ("提示：长按任一" + unit + "设为起点，再长按终点直接连选"));

        int from = dlPickerPage * pageSize;
        int to = Math.min(catalog.size(), from + pageSize);
        for (int i = from; i < to; i++) {
            final int idx = i;
            Models.ChapterItem ch = catalog.get(i);
            boolean sel = dlSelected.contains(idx);
            boolean isAnchor = (idx == dlRangeStart);
            boolean done = isItemDownloaded(bk, ch, isAudio);
            String prefix = isAnchor ? "★ " : (sel ? "☑ " : "☐ ");
            String labelText = prefix + ch.title;
            String sub = done ? ("已下载 · 点击" + (sel ? "取消" : "重下")) : ("未下载 · 点击" + (sel ? "取消" : "勾选"));
            LinearLayout card = addCard(labelText, sub, sel || isAnchor, () -> {
                if (dlSelected.contains(idx)) dlSelected.remove(idx);
                else dlSelected.add(idx);
                int prevScroll = scroll.getScrollY();
                showChapterDownloadPicker(isAudio, onBack, false);
                scroll.post(() -> scroll.scrollTo(0, prevScroll));
            });
            card.setOnLongClickListener(v -> {
                int prevScroll = scroll.getScrollY();
                if (dlRangeStart < 0) {
                    dlRangeStart = idx;
                    dlSelected.add(idx);
                    Toast.makeText(this, "已设起点：第 " + (idx + 1) + " " + unit + "，再长按终点连选", Toast.LENGTH_SHORT).show();
                } else {
                    int a = Math.min(dlRangeStart, idx);
                    int b = Math.max(dlRangeStart, idx);
                    int added = 0;
                    for (int k = a; k <= b; k++) {
                        if (dlSelected.add(k)) added++;
                    }
                    dlRangeStart = -1;
                    Toast.makeText(this, "已连选第 " + (a + 1) + "～" + (b + 1) + " " + unit + "（新增 " + added + "）", Toast.LENGTH_SHORT).show();
                }
                showChapterDownloadPicker(isAudio, onBack, false);
                scroll.post(() -> scroll.scrollTo(0, prevScroll));
                return true;
            });
        }

        if (totalPages > 1) {
            addPair("‹ 上一页", () -> {
                if (dlPickerPage > 0) {
                    dlPickerPage--;
                    showChapterDownloadPicker(isAudio, onBack, false);
                }
            }, "下一页 ›", () -> {
                if (dlPickerPage + 1 < totalPages) {
                    dlPickerPage++;
                    showChapterDownloadPicker(isAudio, onBack, false);
                }
            });
        }
    }

    private void selectForwardRange(Models.BookItem bk, boolean isAudio, int count, Runnable onBack) {
        int start = Math.max(0, chapterIdx);
        int end = Math.min(catalog.size(), start + count);
        for (int i = start; i < end; i++) {
            if (!isItemDownloaded(bk, catalog.get(i), isAudio)) dlSelected.add(i);
        }
        dlPickerPage = start / 25;
        showChapterDownloadPicker(isAudio, onBack, false);
    }

    private void showRangeInputPage(Models.BookItem bk, boolean isAudio, String unit, Runnable onBack) {
        initPage(PAGE_DL_PICKER, "输入下载范围", () -> showChapterDownloadPicker(isAudio, onBack, false), true);
        int total = catalog.size();
        int defStart = Math.max(1, Math.min(total, chapterIdx + 1));
        int defEnd = Math.min(total, defStart + (isAudio ? 9 : 19));

        addNote("共 " + total + " " + unit + "，输入起始和结束编号（自动跳过已下载）");
        addSection("起始" + unit + "号");
        EditText startInput = new EditText(this);
        startInput.setSingleLine(true);
        startInput.setInputType(InputType.TYPE_CLASS_NUMBER);
        startInput.setTextColor(TEXT_WHITE);
        startInput.setHintTextColor(TEXT_MUTED);
        startInput.setText(String.valueOf(defStart));
        startInput.setBackground(roundRect(0xFF2B2731, dp(16)));
        startInput.setPadding(dp(14), dp(10), dp(14), dp(10));
        body.addView(startInput, new LinearLayout.LayoutParams(-1, -2));

        addSection("结束" + unit + "号");
        EditText endInput = new EditText(this);
        endInput.setSingleLine(true);
        endInput.setInputType(InputType.TYPE_CLASS_NUMBER);
        endInput.setTextColor(TEXT_WHITE);
        endInput.setHintTextColor(TEXT_MUTED);
        endInput.setText(String.valueOf(defEnd));
        endInput.setBackground(roundRect(0xFF2B2731, dp(16)));
        endInput.setPadding(dp(14), dp(10), dp(14), dp(10));
        LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(-1, -2);
        elp.bottomMargin = dp(10);
        body.addView(endInput, elp);

        addPillButton("直接下载该范围", true, () -> {
            int[] range = parseRangeInputs(startInput, endInput, total);
            if (range == null) {
                Toast.makeText(this, "请输入有效的" + unit + "号范围", Toast.LENGTH_SHORT).show();
                return;
            }
            dlSelected.clear();
            for (int i = range[0] - 1; i <= range[1] - 1; i++) {
                if (!isItemDownloaded(bk, catalog.get(i), isAudio)) dlSelected.add(i);
            }
            if (dlSelected.isEmpty()) {
                Toast.makeText(this, "该范围全部已下载", Toast.LENGTH_SHORT).show();
                return;
            }
            dlRangeStart = -1;
            startSelectedDownload(isAudio, onBack);
        });

        addPillButton("仅加入选区返回", false, () -> {
            int[] range = parseRangeInputs(startInput, endInput, total);
            if (range == null) {
                Toast.makeText(this, "请输入有效的" + unit + "号范围", Toast.LENGTH_SHORT).show();
                return;
            }
            for (int i = range[0] - 1; i <= range[1] - 1; i++) {
                if (!isItemDownloaded(bk, catalog.get(i), isAudio)) dlSelected.add(i);
            }
            dlPickerPage = (range[0] - 1) / 25;
            dlRangeStart = -1;
            showChapterDownloadPicker(isAudio, onBack, false);
            Toast.makeText(this, "已加入第 " + range[0] + "～" + range[1] + " " + unit, Toast.LENGTH_SHORT).show();
        });

        addSection("一键填入");
        addPair("1～10", () -> {
            startInput.setText("1");
            endInput.setText(String.valueOf(Math.min(total, 10)));
        }, "1～50", () -> {
            startInput.setText("1");
            endInput.setText(String.valueOf(Math.min(total, 50)));
        });
        addPair("当前+10", () -> {
            int s = Math.max(1, chapterIdx + 1);
            startInput.setText(String.valueOf(s));
            endInput.setText(String.valueOf(Math.min(total, s + 9)));
        }, "当前+50", () -> {
            int s = Math.max(1, chapterIdx + 1);
            startInput.setText(String.valueOf(s));
            endInput.setText(String.valueOf(Math.min(total, s + 49)));
        });
    }

    private int[] parseRangeInputs(EditText startInput, EditText endInput, int total) {
        try {
            int s = Integer.parseInt(startInput.getText().toString().trim());
            int e = Integer.parseInt(endInput.getText().toString().trim());
            if (s < 1) s = 1;
            if (e > total) e = total;
            if (s > total || e < 1) return null;
            if (s > e) {
                int tmp = s;
                s = e;
                e = tmp;
            }
            return new int[]{s, e};
        } catch (Throwable ignored) {
            return null;
        }
    }

    private void startSelectedDownload(boolean isAudio, Runnable onBack) {
        if (currentBook == null || catalog.isEmpty() || dlSelected.isEmpty()) return;
        final Models.BookItem bk = currentBook;
        final List<Integer> indices = new ArrayList<>(dlSelected);
        Collections.sort(indices);
        final String unit = (!isAudio && bk.isComic) ? "话" : "章";
        final String title = isAudio ? "下载选中音频" : (bk.isComic ? "下载选中漫画" : "下载选中章节");
        final int seq = requestSeq + 1;

        runTask(title, onBack, () -> {
            int ok = 0;
            int total = indices.size();
            for (int k = 0; k < total; k++) {
                if (requestSeq != seq || isFinishing()) break;
                int idx = indices.get(k);
                if (idx < 0 || idx >= catalog.size()) continue;
                Models.ChapterItem ch = catalog.get(idx);
                final String progress = "正在下载 " + (k + 1) + "/" + total + "：" + ch.title;
                main.post(() -> {
                    if (requestSeq == seq && loadingNoteView != null) loadingNoteView.setText(progress);
                });
                try {
                    if (isAudio) {
                        File existing = store.findDownloadedAudio(bk.id, ch.id);
                        if (existing != null && existing.length() > 1024 && !CencDecryptor.isEncryptedMp4(existing)) {
                            ok++;
                            continue;
                        }
                        AudioEngine.AudioTrack track = AudioEngine.fetchAudioTrack(this, bk.id, ch.id, selectedToneId);
                        File dest = store.audioFile(bk.id, ch.id, track.toneId, track.mimeOrExt);
                        AudioEngine.downloadAudio(track.url, dest, track.encryptionKey, track.isEncrypt);
                        ok++;
                    } else if (bk.isComic) {
                        List<Models.ComicPage> pages = SourceClient.comicPages(this, bk, ch);
                        int pageOk = 0;
                        for (int p = 0; p < pages.size(); p++) {
                            if (requestSeq != seq || isFinishing()) break;
                            File dest = store.comicPageFile(bk.sourceId, bk.id, ch.id, p);
                            if (dest.exists() && dest.length() > 512) {
                                pageOk++;
                                continue;
                            }
                            try {
                                HttpURLConnection conn = (HttpURLConnection) new URL(pages.get(p).url).openConnection();
                                conn.setConnectTimeout(12000);
                                conn.setReadTimeout(20000);
                                conn.setRequestProperty("User-Agent", "Mozilla/5.0");
                                try (InputStream in = conn.getInputStream();
                                     java.io.FileOutputStream out = new java.io.FileOutputStream(dest)) {
                                    byte[] buf = new byte[8192];
                                    int n;
                                    while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
                                }
                                if (dest.length() > 512) pageOk++;
                                else dest.delete();
                            } catch (Throwable ignored) {}
                        }
                        if (pageOk > 0) ok++;
                    } else {
                        if (!store.isChapterCached(bk.sourceId, bk.id, ch.id)) {
                            fetchNovelSmart(bk, ch);
                        }
                        ok++;
                    }
                } catch (Throwable e) {
                    android.util.Log.w("PurpleRead", "selected dl err idx=" + idx + ": " + e.getMessage());
                }
            }
            return ok;
        }, count -> {
            dlSelected.clear();
            onBack.run();
            Toast.makeText(this, "已完成 " + count + "/" + indices.size() + " " + unit, Toast.LENGTH_SHORT).show();
        });
    }

    private void batchCacheNovels(int limit) {
        if (currentBook == null || currentBook.isComic || catalog.isEmpty()) return;
        final Models.BookItem bk = currentBook;
        final int start = chapterIdx;
        final int end = Math.min(catalog.size(), start + Math.max(1, limit));
        runTask("下载后续章节", () -> showBookDetail(this::showResources), () -> {
            int ok = 0;
            int total = end - start;
            for (int i = start; i < end; i++) {
                try {
                    Models.ChapterItem ch = catalog.get(i);
                    if (!store.isChapterCached(bk.sourceId, bk.id, ch.id)) {
                        fetchNovelSmart(bk, ch);
                    }
                    ok++;
                } catch (Throwable ignored) {}
                if (ok % 5 == 0) {
                    android.util.Log.i("PurpleRead", "novel cache progress: " + ok + "/" + total);
                }
            }
            return ok;
        }, count -> {
            showBookDetail(this::showResources);
            Toast.makeText(this, "已缓存 " + count + " 章", Toast.LENGTH_SHORT).show();
        });
    }

    private void batchCacheComics(int chCount) {
        if (currentBook == null || !currentBook.isComic || catalog.isEmpty()) return;
        final Models.BookItem bk = currentBook;
        final int start = chapterIdx;
        final int end = Math.min(catalog.size(), start + Math.max(1, chCount));
        runTask("离线下载漫画", () -> showBookDetail(this::showResources), () -> {
            int okPages = 0;
            for (int c = start; c < end; c++) {
                try {
                    Models.ChapterItem ch = catalog.get(c);
                    List<Models.ComicPage> pages = SourceClient.comicPages(this, bk, ch);
                    for (int p = 0; p < pages.size(); p++) {
                        File dest = store.comicPageFile(bk.sourceId, bk.id, ch.id, p);
                        if (dest.exists() && dest.length() > 512) {
                            okPages++;
                            continue;
                        }
                        try {
                            HttpURLConnection conn = (HttpURLConnection) new URL(pages.get(p).url).openConnection();
                            conn.setConnectTimeout(12000);
                            conn.setReadTimeout(20000);
                            conn.setRequestProperty("User-Agent", "Mozilla/5.0");
                            try (InputStream in = conn.getInputStream();
                                 java.io.FileOutputStream out = new java.io.FileOutputStream(dest)) {
                                byte[] buf = new byte[8192];
                                int n;
                                while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
                            }
                            if (dest.length() > 512) okPages++;
                            else dest.delete();
                        } catch (Throwable ignored) {}
                    }
                } catch (Throwable ignored) {}
            }
            return okPages;
        }, pages -> {
            showBookDetail(this::showResources);
            Toast.makeText(this, "已下载 " + pages + " 页漫画图片", Toast.LENGTH_SHORT).show();
        });
    }

    private void showDownloadManager() {
        initPage(PAGE_DOWNLOADS, "下载管理", this::showResources, true);
        List<File> audioFiles = store.listAllDownloadedAudio();
        List<LocalStore.CacheSummary> caches = store.listAllCaches();

        addSection("离线音频 · " + audioFiles.size() + " 个");
        if (audioFiles.isEmpty()) {
            addNote("暂无下载音频（可在小说「听书」里下载）");
        } else {
            addPillButton("管理全部音频 (" + audioFiles.size() + ")", false, this::showDownloads);
        }

        addSection("小说 / 漫画离线缓存 · " + caches.size() + " 本");
        if (caches.isEmpty()) {
            addCard("暂无章节缓存", "在书籍详情页点「缓存后50章 / 下载整本 / 缓存本话」即可离线阅读", false, this::showDiscover);
            return;
        }
        for (LocalStore.CacheSummary cs : caches) {
            String sizeStr = (cs.bytes / 1024) >= 1024
                ? String.format(Locale.US, "%.1f MB", cs.bytes / 1048576f)
                : (cs.bytes / 1024) + " KB";
            LinearLayout c = addCard((cs.isComic ? "[漫画] " : "[小说] ") + store.cacheDisplayTitle(cs.key),
                "已缓存 " + cs.count + (cs.isComic ? " 话" : " 章") + " · " + sizeStr + " · 长按删除",
                false, null);
            c.setOnLongClickListener(v -> {
                store.deleteRecursive(cs.dir);
                Toast.makeText(this, "已清理缓存", Toast.LENGTH_SHORT).show();
                showDownloadManager();
                return true;
            });
        }
    }

    private void loadCatalog(Models.BookItem book, Runnable onBack, boolean resume, boolean openAudio) {
        runTask("读取目录", onBack, () -> fetchCatalogSmart(book), list -> {
            currentBook = book;
            catalog.clear();
            catalog.addAll(list);
            int saved = savedBookIdx(book);
            if (saved < 0 || saved >= catalog.size()) saved = 0;
            chapterIdx = saved;
            catalogStart = (saved / 15) * 15;
            if (openAudio && !book.isComic && !catalog.isEmpty()) {
                showTtsPanel();
            } else if (resume && !catalog.isEmpty()) {
                openChapter(saved, false);
            } else {
                showCatalog();
            }
        });
    }

    private void showCatalog() {
        String title = currentBook == null ? "目录" : currentBook.title;
        initPage(PAGE_CATALOG, title, this::showHome, false);
        String unit = (currentBook != null && currentBook.isComic) ? "话" : "章";
        addNote(sourceNameById(currentBook == null ? "" : currentBook.sourceId) + " · 共 " + catalog.size() + " " + unit);
        addPair("跳" + unit, this::showJump, "书签", this::showBookmarks);

        int stop = Math.min(catalog.size(), catalogStart + 15);
        for (int i = catalogStart; i < stop; i++) {
            final int idx = i;
            Models.ChapterItem ch = catalog.get(i);
            boolean cached = currentBook != null && store.isChapterCached(currentBook.sourceId, currentBook.id, ch.id);
            addCard(ch.title, cached ? "已离线缓存" : null, i == chapterIdx, () -> openChapter(idx, false));
        }
        if (catalogStart > 0 && stop < catalog.size()) {
            addPair("上一组", () -> { catalogStart = Math.max(0, catalogStart - 15); showCatalog(); },
                "下一组", () -> { catalogStart = stop; showCatalog(); });
        } else if (stop < catalog.size()) {
            addPillButton("下一组", true, () -> { catalogStart = stop; showCatalog(); });
        } else if (catalogStart > 0) {
            addPillButton("上一组", false, () -> { catalogStart = Math.max(0, catalogStart - 15); showCatalog(); });
        }
        if (catalog.size() > 15) {
            addPair("首组", () -> { catalogStart = 0; showCatalog(); },
                "末组", () -> { catalogStart = ((catalog.size() - 1) / 15) * 15; showCatalog(); });
        }
    }

    private void showBookmarks() {
        initPage(PAGE_BOOKMARKS, "书签", this::showCatalog, true);
        List<LocalStore.Bookmark> list = store.bookmarks(currentBook);
        if (list.isEmpty()) {
            addCard("暂无书签", "在阅读器长按菜单点「加书签」即可保存", false, this::showCatalog);
            return;
        }
        for (LocalStore.Bookmark bm : list) {
            addCard(bm.chapterTitle, bm.bookTitle, false, () -> openChapter(bm.chapterIdx, false));
        }
    }

    private void showJump() {
        initPage(PAGE_JUMP, "跳到目录序号", this::showCatalog, false);
        addNote("请输入 1 ～ " + Math.max(1, catalog.size()) + " 之间的序号");
        EditText num = new EditText(this);
        num.setInputType(InputType.TYPE_CLASS_NUMBER);
        num.setHint("例如：100");
        num.setHintTextColor(TEXT_MUTED);
        num.setTextColor(TEXT_WHITE);
        num.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp(15.5f));
        num.setBackgroundTintList(ColorStateList.valueOf(TEXT_WHITE));
        num.setText(String.valueOf(chapterIdx + 1));
        num.setSelection(num.getText().length());
        body.addView(num, new LinearLayout.LayoutParams(-1, -2));
        addGap(10);
        addPillButton("前往", true, () -> {
            try {
                int v = Integer.parseInt(num.getText().toString().trim());
                v = Math.max(1, Math.min(catalog.size(), v));
                catalogStart = ((v - 1) / 15) * 15;
                showCatalog();
            } catch (Exception e) {
                showCatalog();
            }
        });
    }

    private void openChapter(int idx, boolean autoPlayTts) {
        if (currentBook == null || idx < 0 || idx >= catalog.size()) return;
        chapterIdx = idx;
        final Models.BookItem book = currentBook;
        final Models.ChapterItem ch = catalog.get(idx);
        saveProgress(book, idx, ch.title);

        if (book.isComic) {
            runTask("加载漫画", this::showCatalog, () -> SourceClient.comicPages(this, book, ch), pages -> {
                comicPages.clear();
                comicPages.addAll(pages);
                showComicReader();
            });
        } else {
            runTask("加载正文", this::showCatalog, () -> fetchNovelSmart(book, ch), text -> {
                chapterText = text;
                speech.loadChapter(ch.title, text);
                showNovelReader();
                if (autoPlayTts) speech.play();
            });
        }
    }

    // ---------- Minimalist Reader (long-press overlay, NO zoom clutter) ----------

    private void showNovelReader() {
        Models.ChapterItem ch = catalog.get(chapterIdx);
        initPage(PAGE_READER, currentBook.title, this::showCatalog, false);

        int clockColor = themeIdx == 2 ? TEXT_PAPER : TEXT_WHITE;
        int bodyColor = themeIdx == 2 ? TEXT_PAPER : 0xFFEDE8F2;
        int progressColor = themeIdx == 2 ? TEXT_PAPER_MUTED : TEXT_DIM;

        TextView clock = label(clockNow(), 15.5f, clockColor, true);
        clock.setTypeface(Typeface.DEFAULT, Typeface.BOLD_ITALIC);
        clock.setGravity(Gravity.CENTER);
        clock.setPadding(0, dp(2), 0, dp(16));
        body.addView(clock, new LinearLayout.LayoutParams(-1, -2));

        TextView heading = label(ch.title, fontSizeSp, clockColor, true);
        heading.setPadding(0, dp(4), 0, dp(14));
        body.addView(heading, new LinearLayout.LayoutParams(-1, -2));

        TextView content = label(chapterText, fontSizeSp, bodyColor, false);
        content.setLineSpacing(0f, lineMult);
        content.setPadding(0, 0, 0, dp(24));
        body.addView(content, new LinearLayout.LayoutParams(-1, -2));

        TextView footer = label("第 " + (chapterIdx + 1) + "/" + catalog.size() + " 章 · 长按呼出菜单", 12, progressColor, true);
        footer.setGravity(Gravity.CENTER);
        footer.setPadding(0, dp(6), 0, dp(10));
        body.addView(footer, new LinearLayout.LayoutParams(-1, -2));

        // Direct chapter navigation right at the bottom of the chapter (no long-press needed!)
        if (chapterIdx > 0 && chapterIdx + 1 < catalog.size()) {
            addPair("‹ 上一章", () -> openChapter(chapterIdx - 1, false),
                "下一章 ›", () -> openChapter(chapterIdx + 1, false));
        } else if (chapterIdx + 1 < catalog.size()) {
            addPillButton("下一章 ›", true, () -> openChapter(chapterIdx + 1, false));
        } else if (chapterIdx > 0) {
            addPillButton("‹ 上一章", false, () -> openChapter(chapterIdx - 1, false));
        }
        addGap(10);

        View.OnLongClickListener openMenu = v -> {
            v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            toggleReaderOverlay(true);
            return true;
        };
        clock.setOnLongClickListener(openMenu);
        heading.setOnLongClickListener(openMenu);
        content.setOnLongClickListener(openMenu);
        footer.setOnLongClickListener(openMenu);
        scroll.setOnLongClickListener(openMenu);
    }

    private void toggleReaderOverlay(boolean show) {
        if (!show) {
            removeReaderOverlay();
            return;
        }
        removeReaderOverlay();
        readerControlsVisible = true;

        readerOverlay = new LinearLayout(this);
        readerOverlay.setOrientation(LinearLayout.VERTICAL);
        readerOverlay.setGravity(Gravity.CENTER);
        readerOverlay.setBackgroundColor(0xB3000000);
        readerOverlay.setPadding(dp(12), dp(12), dp(12), dp(12));
        readerOverlay.setOnClickListener(v -> toggleReaderOverlay(false));

        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(12), dp(12), dp(12), dp(12));
        panel.setBackground(roundRect(0xFF1F1C24, 24));
        panel.setClickable(true);

        LinearLayout navRow = new LinearLayout(this);
        navRow.setOrientation(LinearLayout.HORIZONTAL);
        TextView backBtn = overlayChip("‹ 返回", false, () -> { toggleReaderOverlay(false); showCatalog(); });
        TextView homeBtn = overlayChip("回首页", false, () -> { toggleReaderOverlay(false); showHome(); });
        LinearLayout.LayoutParams n1 = new LinearLayout.LayoutParams(0, -2, 1f); n1.rightMargin = dp(4);
        LinearLayout.LayoutParams n2 = new LinearLayout.LayoutParams(0, -2, 1f); n2.leftMargin = dp(4);
        navRow.addView(backBtn, n1);
        navRow.addView(homeBtn, n2);
        LinearLayout.LayoutParams nrlp = new LinearLayout.LayoutParams(-1, -2);
        nrlp.bottomMargin = dp(8);
        panel.addView(navRow, nrlp);

        TextView title = label(catalog.get(chapterIdx).title, 13, ACCENT, true);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setGravity(Gravity.CENTER);
        title.setPadding(dp(4), 0, dp(4), dp(8));
        panel.addView(title);

        LinearLayout row1 = new LinearLayout(this);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        TextView btnToc = overlayChip("目录", false, () -> { toggleReaderOverlay(false); showCatalog(); });
        TextView btnTts = overlayChip("听书", true, () -> { toggleReaderOverlay(false); showTtsPanel(); });
        TextView btnBm = overlayChip("加书签", false, () -> {
            store.addBookmark(currentBook, chapterIdx, catalog.get(chapterIdx).title);
            toggleReaderOverlay(false);
            Toast.makeText(this, "已添加书签", Toast.LENGTH_SHORT).show();
        });
        LinearLayout.LayoutParams c1 = new LinearLayout.LayoutParams(0, -2, 1f); c1.rightMargin = dp(3);
        LinearLayout.LayoutParams c2 = new LinearLayout.LayoutParams(0, -2, 1.1f); c2.leftMargin = dp(2); c2.rightMargin = dp(2);
        LinearLayout.LayoutParams c3 = new LinearLayout.LayoutParams(0, -2, 1f); c3.leftMargin = dp(3);
        row1.addView(btnToc, c1);
        row1.addView(btnTts, c2);
        row1.addView(btnBm, c3);
        LinearLayout.LayoutParams r1lp = new LinearLayout.LayoutParams(-1, -2);
        r1lp.bottomMargin = dp(8);
        panel.addView(row1, r1lp);

        LinearLayout row2 = new LinearLayout(this);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        TextView prevBtn = overlayChip("上一章", false, () -> {
            toggleReaderOverlay(false);
            if (chapterIdx > 0) openChapter(chapterIdx - 1, false);
        });
        TextView nextBtn = overlayChip("下一章", false, () -> {
            toggleReaderOverlay(false);
            if (chapterIdx + 1 < catalog.size()) openChapter(chapterIdx + 1, false);
        });
        LinearLayout.LayoutParams p1 = new LinearLayout.LayoutParams(0, -2, 1f); p1.rightMargin = dp(4);
        LinearLayout.LayoutParams p2 = new LinearLayout.LayoutParams(0, -2, 1f); p2.leftMargin = dp(4);
        row2.addView(prevBtn, p1);
        row2.addView(nextBtn, p2);
        panel.addView(row2, new LinearLayout.LayoutParams(-1, -2));

        readerOverlay.addView(panel, new LinearLayout.LayoutParams(-1, -2));
        rootOverlay.addView(readerOverlay, new FrameLayout.LayoutParams(-1, -1));
    }

    private TextView overlayChip(String text, boolean primary, Runnable onClick) {
        TextView tv = label(text, 12.5f, primary ? ACCENT_DARK_TEXT : TEXT_WHITE, true);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(dp(4), dp(10), dp(4), dp(10));
        tv.setBackground(ripple(primary ? ACCENT : SURFACE_CARD, primary ? RIPPLE_LIGHT : RIPPLE_DARK, 999));
        tv.setOnClickListener(v -> onClick.run());
        return tv;
    }

    // ---------- Official Fanqie Audio + Download + System TTS ----------

    private void showTtsPanel() {
        final boolean fromReader = (page == PAGE_READER);
        initPage(PAGE_TTS, "听书朗读", fromReader ? this::showNovelReader : this::showHome, true);

        String chTitle = (currentBook != null && chapterIdx >= 0 && chapterIdx < catalog.size())
            ? catalog.get(chapterIdx).title : "尚未打开小说章节";
        boolean isFq = currentBook != null && Models.SRC_FQ_NOVEL.equals(currentBook.sourceId);
        File localAudio = (currentBook != null && !catalog.isEmpty())
            ? store.findDownloadedAudio(currentBook.id, catalog.get(chapterIdx).id) : null;

        LinearLayout card = addCard(chTitle,
            (localAudio != null ? "已下载离线音频 · " : "") + (isFq ? "番茄音色：" + selectedToneName : lastTtsStatus),
            true, null);
        if (card.getChildCount() > 1) {
            audioStatusView = (TextView) card.getChildAt(1);
            ttsPageStatus = audioStatusView;
        }

        // Progress seekbar for official / downloaded audio
        audioSeek = new SeekBar(this);
        audioSeek.setProgressTintList(ColorStateList.valueOf(ACCENT));
        audioSeek.setThumbTintList(ColorStateList.valueOf(ACCENT));
        audioSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {}
            @Override
            public void onStartTrackingTouch(SeekBar seekBar) { userSeeking = true; }
            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
                userSeeking = false;
                audio.seekTo(seekBar.getProgress());
            }
        });
        body.addView(audioSeek, new LinearLayout.LayoutParams(-1, -2));
        audioTimeView = label(lastAudioStatus, 11.5f, TEXT_MUTED, false);
        audioTimeView.setGravity(Gravity.CENTER);
        audioTimeView.setPadding(0, 0, 0, dp(6));
        body.addView(audioTimeView, new LinearLayout.LayoutParams(-1, -2));

        if (isFq && !catalog.isEmpty()) {
            audioPlayBtn = addPillButton(audio.isPlaying() ? "暂停播放" : (audio.isPaused() ? "继续播放" : (localAudio != null ? "播放离线音频" : "番茄官方朗读")),
                true, () -> {
                    if (audio.isPlaying() || audio.isPaused()) audio.togglePause();
                    else playOfficialAudio(false);
                });
            addPair("下载音频", () -> playOfficialAudio(true), "切换音色", this::showTones);
            addPillButton("自选章节下载音频", false, () -> showChapterDownloadPicker(true, this::showTtsPanel, true));
        }

        // System TTS fallback / offline export
        addSection("系统 TTS（离线/TXT 通用）");
        ttsPlayBtn = addPillButton(speech.isPlaying() ? "暂停系统朗读" : "系统 TTS 朗读", !isFq, () -> {
            audio.stop();
            if (chapterText.isEmpty() && currentBook != null && !catalog.isEmpty()) {
                runTask("加载正文", this::showTtsPanel, () -> fetchNovelSmart(currentBook, catalog.get(chapterIdx)), t -> {
                    chapterText = t;
                    speech.loadChapter(catalog.get(chapterIdx).title, t);
                    speech.play();
                    showTtsPanel();
                });
                return;
            }
            speech.toggle();
        });
        if (!isFq && !chapterText.isEmpty() && currentBook != null && !catalog.isEmpty()) {
            addPillButton("导出 WAV 离线音频", false, () -> {
                File out = store.audioFile(currentBook.id, catalog.get(chapterIdx).id, "tts", "wav");
                Toast.makeText(this, "正在后台合成 WAV…", Toast.LENGTH_SHORT).show();
                speech.synthesizeChapterToFile(out,
                    () -> Toast.makeText(this, "已保存 WAV：" + out.getName(), Toast.LENGTH_SHORT).show(),
                    () -> Toast.makeText(this, "合成失败，请检查系统语音包", Toast.LENGTH_SHORT).show());
            });
        }

        addPair("上一章", () -> {
            if (currentBook != null && chapterIdx > 0) {
                chapterIdx--;
                saveProgress(currentBook, chapterIdx, catalog.get(chapterIdx).title);
                if (isFq) playOfficialAudio(false);
                else openChapter(chapterIdx, true);
            }
        }, "下一章", () -> {
            if (currentBook != null && chapterIdx + 1 < catalog.size()) {
                chapterIdx++;
                saveProgress(currentBook, chapterIdx, catalog.get(chapterIdx).title);
                if (isFq) playOfficialAudio(false);
                else openChapter(chapterIdx, true);
            }
        });

        addSection("语速 · " + fmtSpeed(audio.getSpeed()));
        addPair("0.8x", () -> setSpeed(0.8f), "1.0x", () -> setSpeed(1.0f));
        addPair("1.25x", () -> setSpeed(1.25f), "1.5x", () -> setSpeed(1.5f));
        addPair("1.75x", () -> setSpeed(1.75f), "2.0x", () -> setSpeed(2.0f));
        addPair("2.5x", () -> setSpeed(2.5f), "3.0x", () -> setSpeed(3.0f));
        addPillButton("已下载音频管理", false, this::showDownloads);
    }

    private void playOfficialAudio(boolean downloadOnly) {
        if (currentBook == null || catalog.isEmpty()) return;
        final Models.BookItem bk = currentBook;
        final Models.ChapterItem ch = catalog.get(chapterIdx);
        speech.stop();

        if (!downloadOnly) {
            File local = store.findDownloadedAudio(bk.id, ch.id);
            if (local != null && !CencDecryptor.isEncryptedMp4(local)) {
                audio.playSource(local.getAbsolutePath(), true);
                return;
            }
        }
        if (audioStatusView != null) audioStatusView.setText(downloadOnly ? "正在解析并下载…" : "正在缓冲番茄官方音频…");
        io.execute(() -> {
            try {
                AudioEngine.AudioTrack track = AudioEngine.fetchAudioTrack(this, bk.id, ch.id, selectedToneId);
                File dest = store.audioFile(bk.id, ch.id, track.toneId, track.mimeOrExt);
                if (!dest.exists() || dest.length() < 1024 || CencDecryptor.isEncryptedMp4(dest)) {
                    AudioEngine.downloadAudio(track.url, dest, track.encryptionKey, track.isEncrypt);
                }
                if (downloadOnly) {
                    main.post(() -> {
                        if (audioStatusView != null) audioStatusView.setText("下载完成：" + (dest.length() / 1024) + " KB");
                        Toast.makeText(this, "已下载离线音频", Toast.LENGTH_SHORT).show();
                    });
                } else {
                    main.post(() -> audio.playSource(dest.getAbsolutePath(), true));
                }
            } catch (Throwable e) {
                final String msg = e.getMessage() == null ? "官方朗读暂不可用" : e.getMessage();
                main.post(() -> {
                    if (audioStatusView != null) audioStatusView.setText(msg);
                    Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
                });
            }
        });
    }

    private void showTones() {
        if (currentBook == null) return;
        runTask("获取官方音色", this::showTtsPanel, () -> AudioEngine.fetchTones(this, currentBook.id), list -> {
            tones.clear();
            tones.addAll(list);
            initPage(PAGE_TONES, "切换音色", this::showTtsPanel, true);
            List<AudioEngine.VoiceTone> human = new ArrayList<>();
            List<AudioEngine.VoiceTone> ai = new ArrayList<>();
            for (AudioEngine.VoiceTone t : tones) {
                if (t.tag != null && t.tag.startsWith("真人")) human.add(t);
                else ai.add(t);
            }
            if (!human.isEmpty()) {
                addSection("真人讲书 · " + human.size());
                for (AudioEngine.VoiceTone t : human) addToneCard(t);
            }
            if (!ai.isEmpty()) {
                addSection("智能朗读 · " + ai.size());
                for (AudioEngine.VoiceTone t : ai) addToneCard(t);
            }
        });
    }

    private void addToneCard(AudioEngine.VoiceTone t) {
        addCard(t.name, t.tag + " · tone_id " + t.id, t.id.equals(selectedToneId), () -> {
            selectedToneId = t.id;
            selectedToneName = t.name;
            prefs.edit().putString("tone_id", t.id).putString("tone_name", t.name).apply();
            Toast.makeText(this, "已切换音色：" + t.name, Toast.LENGTH_SHORT).show();
            showTtsPanel();
            playOfficialAudio(false);
        });
    }

    private void showDownloads() {
        initPage(PAGE_DOWNLOADS, "已下载音频", this::showSettings, true);
        List<File> files = store.listAllDownloadedAudio();
        if (files.isEmpty()) {
            addCard("暂无下载音频", "在番茄小说「听书」里点「下载本章音频」即可离线听", false, this::showDiscover);
            return;
        }
        addNote("共 " + files.size() + " 个离线音频，点播放，长按删除");
        for (File f : files) {
            LinearLayout c = addCard(f.getName(), (f.length() / 1024) + " KB · 点击播放 / 长按删除", false, () -> {
                speech.stop();
                audio.playSource(f.getAbsolutePath(), true);
                Toast.makeText(this, "正在播放：" + f.getName(), Toast.LENGTH_SHORT).show();
            });
            c.setOnLongClickListener(v -> {
                f.delete();
                Toast.makeText(this, "已删除", Toast.LENGTH_SHORT).show();
                showDownloads();
                return true;
            });
        }
    }

    private void showComicReader() {
        Models.ChapterItem ch = catalog.get(chapterIdx);
        initPage(PAGE_COMIC, currentBook.title, this::showCatalog, false);
        addNote(ch.title + " · 共 " + comicPages.size() + " 页 · 双指缩放/双击放大，可自由拖动");

        for (int i = 0; i < comicPages.size(); i++) {
            final Models.ComicPage cp = comicPages.get(i);
            final FrameLayout slot = new FrameLayout(this);
            slot.setBackground(roundRect(SURFACE_CARD, 12));
            slot.setMinimumHeight(dp(160));
            final TextView status = label("第 " + (i + 1) + " 页加载中…", 12, TEXT_MUTED, false);
            status.setGravity(Gravity.CENTER);
            slot.addView(status, new FrameLayout.LayoutParams(-1, dp(160)));
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(-1, -2);
            slp.bottomMargin = dp(6);
            body.addView(slot, slp);
            File cachedFile = store.comicPageFile(currentBook.sourceId, currentBook.id, ch.id, i);
            loadComicImage(cp.url, cachedFile, slot, status, i + 1);
        }
        addGap(8);
        if (chapterIdx > 0 && chapterIdx + 1 < catalog.size()) {
            addPair("上一话", () -> openChapter(chapterIdx - 1, false),
                "下一话", () -> openChapter(chapterIdx + 1, false));
        } else if (chapterIdx + 1 < catalog.size()) {
            addPillButton("下一话", true, () -> openChapter(chapterIdx + 1, false));
        } else if (chapterIdx > 0) {
            addPillButton("上一话", false, () -> openChapter(chapterIdx - 1, false));
        }
    }

    private void loadComicImage(String urlStr, File cachedFile, FrameLayout slot, TextView status, int pageNum) {
        final int seq = requestSeq;
        io.execute(() -> {
            Bitmap bmp = null;
            try {
                byte[] bytes;
                if (cachedFile != null && cachedFile.exists() && cachedFile.length() > 512) {
                    try (java.io.FileInputStream in = new java.io.FileInputStream(cachedFile);
                         ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
                        byte[] buf = new byte[8192];
                        int n;
                        while ((n = in.read(buf)) != -1) bos.write(buf, 0, n);
                        bytes = bos.toByteArray();
                    }
                } else {
                    HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
                    conn.setConnectTimeout(12000);
                    conn.setReadTimeout(20000);
                    conn.setRequestProperty("User-Agent", "Mozilla/5.0");
                    try (InputStream in = conn.getInputStream();
                         ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
                        byte[] buf = new byte[8192];
                        int n;
                        while ((n = in.read(buf)) != -1) bos.write(buf, 0, n);
                        bytes = bos.toByteArray();
                    }
                }
                BitmapFactory.Options opt = new BitmapFactory.Options();
                opt.inJustDecodeBounds = true;
                BitmapFactory.decodeByteArray(bytes, 0, bytes.length, opt);
                int sample = 1;
                while (opt.outWidth / sample > 720) sample *= 2;
                opt.inJustDecodeBounds = false;
                opt.inSampleSize = sample;
                bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.length, opt);
            } catch (Throwable ignored) {}
            final Bitmap result = bmp;
            main.post(() -> {
                if (seq != requestSeq || isFinishing()) {
                    if (result != null) result.recycle();
                    return;
                }
                if (result == null) {
                    status.setText("第 " + pageNum + " 页加载失败 · 点此重试");
                    status.setOnClickListener(v -> { status.setText("重试中…"); loadComicImage(urlStr, cachedFile, slot, status, pageNum); });
                } else {
                    slot.removeAllViews();
                    ImageView iv = new ImageView(this);
                    iv.setImageBitmap(result);
                    iv.setAdjustViewBounds(true);
                    iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                    slot.addView(iv, new FrameLayout.LayoutParams(-1, -2));
                }
            });
        });
    }

    // ---------- Settings (with Overall UI Scaling) ----------

    private void showSettings() {
        initPage(PAGE_SETTINGS, "设置", this::showHome, true);
        addIconMenuRow(R.drawable.ic_listen, "下载管理",
            store.listAllCaches().size() + " 本缓存 · " + store.listAllDownloadedAudio().size() + " 音频",
            this::showDownloadManager);
        addIconMenuRow(R.drawable.ic_resource, "排版与主题", fontSizeSp + "sp · " + (themeIdx == 2 ? "暖纸护眼" : "纯黑夜间"), this::showStylePage);
        addIconMenuRow(R.drawable.ic_discover, "书源管理", "当前：" + currentSource.name, this::showSources);

        final TextView scaleLabel = label("整体缩放 · " + Math.round(uiScale * 100f) + "%", 13, ACCENT, true);
        scaleLabel.setPadding(dp(12), dp(12), dp(12), dp(4));
        body.addView(scaleLabel);

        SeekBar scaleBar = new SeekBar(this);
        scaleBar.setMax(60); // 75% .. 135%
        scaleBar.setProgress(Math.max(0, Math.min(60, Math.round((uiScale - 0.75f) * 100f))));
        scaleBar.setProgressTintList(ColorStateList.valueOf(ACCENT));
        scaleBar.setThumbTintList(ColorStateList.valueOf(ACCENT));
        scaleBar.setOnSeekBarChangeListener(new ScaleSeekListener(scaleLabel));
        LinearLayout.LayoutParams sblp = new LinearLayout.LayoutParams(-1, -2);
        sblp.bottomMargin = dp(8);
        body.addView(scaleBar, sblp);

        addPair("缩小 (−5%)", () -> applyUiScale(uiScale - 0.05f), "放大 (+5%)", () -> applyUiScale(uiScale + 0.05f));
        addPillButton("重置为 100%", false, () -> applyUiScale(1.0f));
    }

    private void applyUiScale(float next) {
        uiScale = Math.max(0.75f, Math.min(1.35f, Math.round(next * 100f) / 100f));
        prefs.edit().putFloat("ui_scale", uiScale).apply();
        showSettings();
    }

    private final class ScaleSeekListener implements SeekBar.OnSeekBarChangeListener {
        private final TextView labelView;
        ScaleSeekListener(TextView labelView) { this.labelView = labelView; }
        @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
            uiScale = (75 + progress) / 100f;
            labelView.setText("整体缩放 · " + Math.round(uiScale * 100f) + "%");
        }
        @Override public void onStartTrackingTouch(SeekBar seekBar) {}
        @Override public void onStopTrackingTouch(SeekBar seekBar) {
            prefs.edit().putFloat("ui_scale", uiScale).apply();
            showSettings();
        }
    }

    private void showStylePage() {
        final boolean fromReader = (page == PAGE_READER);
        initPage(PAGE_STYLE, "排版与主题", fromReader ? this::showNovelReader : this::showSettings, false);

        final TextView sizeLabel = label("正文字号 · " + fontSizeSp + "sp", 13, ACCENT, true);
        sizeLabel.setPadding(dp(12), dp(6), dp(12), dp(4));
        body.addView(sizeLabel);

        final TextView preview = label("天地玄黄，宇宙洪荒。", fontSizeSp, TEXT_WHITE, false);
        preview.setLineSpacing(0f, lineMult);
        preview.setPadding(dp(14), dp(10), dp(14), dp(10));
        preview.setBackground(roundRect(SURFACE_CARD, 18));
        LinearLayout.LayoutParams prlp = new LinearLayout.LayoutParams(-1, -2);
        prlp.bottomMargin = dp(8);
        body.addView(preview, prlp);

        SeekBar sizeBar = new SeekBar(this);
        sizeBar.setMax(22);
        sizeBar.setProgress(Math.max(0, Math.min(22, fontSizeSp - 12)));
        sizeBar.setProgressTintList(ColorStateList.valueOf(ACCENT));
        sizeBar.setThumbTintList(ColorStateList.valueOf(ACCENT));
        sizeBar.setOnSeekBarChangeListener(new SizeSeekListener(sizeLabel, preview));
        LinearLayout.LayoutParams sblp = new LinearLayout.LayoutParams(-1, -2);
        sblp.bottomMargin = dp(6);
        body.addView(sizeBar, sblp);

        addPair("缩小 (−1)", () -> setFont(Math.max(12, fontSizeSp - 1)), "放大 (+1)", () -> setFont(Math.min(34, fontSizeSp + 1)));

        final TextView lineLabel = label("行距 · " + String.format(Locale.US, "%.2f", lineMult) + "x", 13, ACCENT, true);
        lineLabel.setPadding(dp(12), dp(8), dp(12), dp(4));
        body.addView(lineLabel);

        SeekBar lineBar = new SeekBar(this);
        lineBar.setMax(110);
        lineBar.setProgress(Math.max(0, Math.min(110, Math.round((lineMult - 1.10f) * 100f))));
        lineBar.setProgressTintList(ColorStateList.valueOf(ACCENT));
        lineBar.setThumbTintList(ColorStateList.valueOf(ACCENT));
        lineBar.setOnSeekBarChangeListener(new LineSeekListener(lineLabel, preview));
        LinearLayout.LayoutParams lblp = new LinearLayout.LayoutParams(-1, -2);
        lblp.bottomMargin = dp(8);
        body.addView(lineBar, lblp);

        addSection("主题");
        addCard("纯黑夜间", "AMOLED 省电纯黑底（氢电子书同款）", themeIdx != 2, () -> applyReaderTheme(0));
        addCard("暖纸护眼", "浅色纸面阅读体验", themeIdx == 2, () -> applyReaderTheme(2));
    }

    private final class SizeSeekListener implements SeekBar.OnSeekBarChangeListener {
        private final TextView labelView, previewView;
        SizeSeekListener(TextView l, TextView p) { labelView = l; previewView = p; }
        @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
            fontSizeSp = 12 + progress;
            labelView.setText("正文字号 · " + fontSizeSp + "sp");
            previewView.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp(fontSizeSp));
        }
        @Override public void onStartTrackingTouch(SeekBar seekBar) {}
        @Override public void onStopTrackingTouch(SeekBar seekBar) { prefs.edit().putInt("font_size", fontSizeSp).apply(); }
    }

    private final class LineSeekListener implements SeekBar.OnSeekBarChangeListener {
        private final TextView labelView, previewView;
        LineSeekListener(TextView l, TextView p) { labelView = l; previewView = p; }
        @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
            lineMult = 1.10f + progress / 100f;
            labelView.setText("行距 · " + String.format(Locale.US, "%.2f", lineMult) + "x");
            previewView.setLineSpacing(0f, lineMult);
        }
        @Override public void onStartTrackingTouch(SeekBar seekBar) {}
        @Override public void onStopTrackingTouch(SeekBar seekBar) { prefs.edit().putFloat("line_mult", lineMult).apply(); }
    }

    private void setFont(int spVal) {
        fontSizeSp = spVal;
        prefs.edit().putInt("font_size", spVal).apply();
        showStylePage();
    }

    private void applyReaderTheme(int idx) {
        themeIdx = idx;
        prefs.edit().putInt("theme_idx", idx).apply();
        showStylePage();
    }

    private String fmtSpeed(float s) {
        if (Math.abs(s - Math.round(s)) < 0.01f) return Math.round(s) + ".0x";
        return s + "x";
    }

    private void setSpeed(float rate) {
        audio.setSpeed(rate);
        speech.setSpeed(rate);
        prefs.edit().putFloat("audio_speed", rate).apply();
        int prevScroll = scroll.getScrollY();
        showTtsPanel();
        scroll.post(() -> scroll.scrollTo(0, prevScroll));
        Toast.makeText(this, "语速已切换为 " + fmtSpeed(rate), Toast.LENGTH_SHORT).show();
    }

    private String sourceNameById(String id) {
        if ("local".equals(id)) return "本地 TXT";
        BookSourceManager.ManagedSource ms = sourceManager.findById(id);
        if (ms != null) return ms.name;
        for (Models.SourceItem s : sources) {
            if (s.id.equals(id)) return s.name;
        }
        return "在线书源";
    }
}
