package com.gemini.purplereader;

import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import java.util.*;

public final class SpeechPlayer {
    interface Listener {
        void onStateChanged(boolean playing, String status, int paragraphIndex, String preview);
        void onChapterFinished();
    }

    private final Context context;
    private final Handler main = new Handler(Looper.getMainLooper());
    private TextToSpeech tts;
    private boolean initialized;
    private boolean engineReady;
    private String lastError = "";
    private final List<String> paragraphs = new ArrayList<>();
    private int currentIndex;
    private boolean playing;
    private float speed = 1.0f;
    private Listener listener;

    SpeechPlayer(Context context, Listener listener) {
        this.context = context.getApplicationContext();
        this.listener = listener;
    }

    void setListener(Listener listener) {
        this.listener = listener;
    }

    boolean isPlaying() {
        return playing;
    }

    float getSpeed() {
        return speed;
    }

    int getCurrentIndex() {
        return currentIndex;
    }

    void setSpeed(float rate) {
        speed = rate;
        if (tts != null) {
            tts.setSpeechRate(speed);
        }
        notifyState(playing ? "朗读中 · " + speed + "x" : "语速 " + speed + "x");
    }

    void loadChapter(String title, String body) {
        stop();
        paragraphs.clear();
        if (title != null && !title.trim().isEmpty()) {
            paragraphs.add(title.trim());
        }
        if (body != null) {
            for (String line : body.split("[\\r\\n]+")) {
                String t = line.replace('\u3000', ' ').trim();
                if (!t.isEmpty()) {
                    paragraphs.add(t);
                }
            }
        }
        currentIndex = 0;
    }

    void toggle() {
        if (playing) {
            stop();
        } else {
            play();
        }
    }

    void play() {
        if (paragraphs.isEmpty()) {
            notifyState("当前没有可朗读的正文");
            return;
        }
        playing = true;
        if (!initialized) {
            initialized = true;
            notifyState("正在初始化语音引擎…");
            try {
                tts = new TextToSpeech(context, status -> main.post(() -> onInit(status)));
            } catch (Throwable t) {
                playing = false;
                lastError = "系统未提供 TTS 语音服务";
                notifyState(lastError);
            }
            return;
        }
        if (!engineReady) {
            playing = false;
            notifyState(lastError.isEmpty() ? "语音引擎不可用，请在系统设置中安装中文语音" : lastError);
            return;
        }
        speakCurrent();
    }

    void stop() {
        playing = false;
        if (tts != null) {
            try {
                tts.stop();
            } catch (Throwable ignored) {}
        }
        notifyState("已暂停");
    }

    void nextParagraph() {
        if (currentIndex + 1 < paragraphs.size()) {
            currentIndex++;
            if (playing && engineReady) {
                speakCurrent();
            } else {
                notifyState("已跳到第 " + (currentIndex + 1) + " 段");
            }
        }
    }

    void prevParagraph() {
        if (currentIndex > 0) {
            currentIndex--;
            if (playing && engineReady) {
                speakCurrent();
            } else {
                notifyState("已跳到第 " + (currentIndex + 1) + " 段");
            }
        }
    }

    void release() {
        playing = false;
        if (tts != null) {
            try {
                tts.stop();
                tts.shutdown();
            } catch (Throwable ignored) {}
            tts = null;
        }
        initialized = false;
        engineReady = false;
    }

    void synthesizeChapterToFile(java.io.File outFile, Runnable onOk, Runnable onFail) {
        if (paragraphs.isEmpty()) {
            if (onFail != null) onFail.run();
            return;
        }
        StringBuilder sb = new StringBuilder();
        for (String p : paragraphs) {
            if (sb.length() > 3500) break;
            sb.append(p).append('\n');
        }
        Runnable doSynth = () -> {
            if (tts == null || !engineReady) {
                if (onFail != null) onFail.run();
                return;
            }
            try {
                String uid = "dl_" + System.currentTimeMillis();
                int rc = tts.synthesizeToFile(sb.toString(), null, outFile, uid);
                if (rc == TextToSpeech.SUCCESS) {
                    main.postDelayed(() -> {
                        if (outFile.exists() && outFile.length() > 1024) {
                            if (onOk != null) onOk.run();
                        } else {
                            if (onFail != null) onFail.run();
                        }
                    }, 2200);
                } else {
                    if (onFail != null) onFail.run();
                }
            } catch (Throwable e) {
                if (onFail != null) onFail.run();
            }
        };
        if (!initialized) {
            initialized = true;
            tts = new TextToSpeech(context, status -> main.post(() -> {
                onInit(status);
                doSynth.run();
            }));
        } else {
            doSynth.run();
        }
    }

    static Intent openTtsSettingsIntent() {
        Intent i = new Intent("com.android.settings.TTS_SETTINGS");
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return i;
    }

    private void onInit(int status) {
        if (status != TextToSpeech.SUCCESS || tts == null) {
            engineReady = false;
            playing = false;
            lastError = "未检测到系统 TTS 语音引擎";
            notifyState(lastError);
            return;
        }
        int langRes = tts.setLanguage(Locale.SIMPLIFIED_CHINESE);
        if (langRes == TextToSpeech.LANG_MISSING_DATA || langRes == TextToSpeech.LANG_NOT_SUPPORTED) {
            langRes = tts.setLanguage(Locale.CHINESE);
        }
        tts.setSpeechRate(speed);
        tts.setOnUtteranceProgressListener(new ProgressCallback());
        engineReady = true;
        if (langRes == TextToSpeech.LANG_MISSING_DATA || langRes == TextToSpeech.LANG_NOT_SUPPORTED) {
            lastError = "缺少中文语音包，将尝试默认语音朗读";
        }
        if (playing) {
            speakCurrent();
        } else {
            notifyState("语音引擎已就绪");
        }
    }

    private void speakCurrent() {
        if (!playing || tts == null || !engineReady) return;
        if (currentIndex < 0 || currentIndex >= paragraphs.size()) currentIndex = 0;
        String text = paragraphs.get(currentIndex);
        String uttId = "p_" + currentIndex + "_" + System.currentTimeMillis();
        int rc = tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, uttId);
        if (rc == TextToSpeech.ERROR) {
            playing = false;
            notifyState("朗读失败，请检查系统语音设置");
            return;
        }
        notifyState(playing ? "朗读中 · 第 " + (currentIndex + 1) + "/" + paragraphs.size() + " 段" : "已暂停");
    }

    private final class ProgressCallback extends UtteranceProgressListener {
        @Override
        public void onStart(String utteranceId) {}

        @Override
        public void onDone(String utteranceId) {
            main.post(() -> {
                if (!playing) return;
                if (currentIndex + 1 < paragraphs.size()) {
                    currentIndex++;
                    speakCurrent();
                } else {
                    playing = false;
                    notifyState("本章朗读完成");
                    if (listener != null) listener.onChapterFinished();
                }
            });
        }

        @Override
        public void onError(String utteranceId) {
            main.post(() -> {
                playing = false;
                notifyState("朗读出错，请检查系统语音包");
            });
        }
    }

    private void notifyState(String status) {
        if (listener == null) return;
        String preview = "";
        if (!paragraphs.isEmpty() && currentIndex >= 0 && currentIndex < paragraphs.size()) {
            preview = paragraphs.get(currentIndex);
            if (preview.length() > 42) preview = preview.substring(0, 42) + "…";
        }
        listener.onStateChanged(playing, status, currentIndex, preview);
    }
}
