package com.lowh202.h2rebuild;

import android.content.Context;
import android.util.AtomicFile;
import android.util.Log;
import java.io.*;
import java.net.*;
import java.nio.*;
import java.security.SecureRandom;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;

/**
 * In-process JNI adapter for novel-sound 1.0.208+224 FRB v2.13.0 core.
 * Kept in package com.lowh202.h2rebuild so libh2fq.so JNI symbols bind directly.
 */
public final class FqCore {
    private static native int setup();
    private static native boolean call(int op, long port, byte[] data);

    private static final Map<Long, ArrayBlockingQueue<byte[]>> replies = new ConcurrentHashMap<>();
    private static final java.util.concurrent.atomic.AtomicLong seq = new java.util.concurrent.atomic.AtomicLong(100);
    private static boolean ready;

    private static void receive(long id, byte[] data) {
        ArrayBlockingQueue<byte[]> box = replies.get(id);
        if (box != null) {
            box.offer(data == null ? new byte[0] : data);
        }
    }

    private static ByteBuffer input() {
        return ByteBuffer.allocate(8192).order(ByteOrder.LITTLE_ENDIAN);
    }

    private static ByteBuffer put(ByteBuffer b, String s) throws IOException {
        byte[] data = s.getBytes("UTF-8");
        return b.putInt(data.length).put(data);
    }

    private static String string(ByteBuffer b) throws IOException {
        int n = b.getInt();
        if (n < 0 || n > b.remaining()) {
            throw new IOException("response length");
        }
        String s = new String(b.array(), b.position(), n, "UTF-8");
        b.position(b.position() + n);
        return s;
    }

    private static ByteBuffer run(int op, ByteBuffer b) throws Exception {
        long id = seq.incrementAndGet();
        ArrayBlockingQueue<byte[]> box = new ArrayBlockingQueue<>(1);
        replies.put(id, box);
        try {
            byte[] request = Arrays.copyOf(b.array(), b.position());
            try {
                if (!call(op, id, request)) {
                    throw new IOException("bridge");
                }
            } finally {
                if (op == 6) {
                    Arrays.fill(request, (byte) 0);
                    Arrays.fill(b.array(), (byte) 0);
                }
            }
            byte[] answer = box.poll(35, TimeUnit.SECONDS);
            if (answer == null) {
                throw new SocketTimeoutException();
            }
            if (answer.length == 0 || answer[0] != 0) {
                Log.w("PurpleRead", "native response " + op + ":" + (answer.length == 0 ? -1 : answer[0]));
                throw new IllegalStateException("提示：番茄接口暂不可用，请稍后重试。");
            }
            ByteBuffer result = ByteBuffer.wrap(answer).order(ByteOrder.LITTLE_ENDIAN);
            result.get();
            return result;
        } finally {
            replies.remove(id);
        }
    }

    private static void install(Context c, File dir, String name) throws Exception {
        File target = new File(dir, name);
        if (!target.getParentFile().isDirectory() && !target.getParentFile().mkdirs()) {
            throw new IOException();
        }
        AtomicFile output = new AtomicFile(target);
        String asset = name.equals("config/device_pool.json") ? "config/device_pool.example.json" : name;
        try (InputStream in = c.getAssets().open("fqcore/" + asset)) {
            FileOutputStream stream = output.startWrite();
            try {
                byte[] bytes = new byte[8192];
                int n;
                while ((n = in.read(bytes)) != -1) {
                    stream.write(bytes, 0, n);
                }
                output.finishWrite(stream);
            } catch (Exception e) {
                output.failWrite(stream);
                throw e;
            }
        }
    }

    public static synchronized void init(Context c) throws Exception {
        if (ready) {
            return;
        }
        System.loadLibrary("h2fq");
        int rc = setup();
        if (rc != 0) {
            throw new IllegalStateException("提示：番茄组件未加载 · " + rc);
        }
        File dir = new File(c.getNoBackupFilesDir(), "fq208");
        for (String part : new String[]{"config", "filters"}) {
            String[] names = c.getAssets().list("fqcore/" + part);
            if (names == null || names.length == 0) {
                throw new IOException("assets");
            }
            for (String name : names) {
                install(c, dir, part + "/" + name);
            }
        }
        String base = dir.getPath() + "/config/";
        File devices = new File(base + "device_pool.json");
        if (!devices.exists()) {
            install(c, dir, "config/device_pool.json");
        }
        AtomicFile secret = new AtomicFile(new File(dir, "pool.local"));
        byte[] key;
        if (secret.getBaseFile().exists()) {
            key = secret.readFully();
        } else {
            key = new byte[32];
            new SecureRandom().nextBytes(key);
            FileOutputStream out = secret.startWrite();
            try {
                out.write(key);
                secret.finishWrite(out);
            } catch (IOException e) {
                secret.failWrite(out);
                throw e;
            }
        }
        if (key.length != 32) {
            throw new IOException();
        }
        try {
            run(6, input().putInt(key.length).put(key));
        } finally {
            Arrays.fill(key, (byte) 0);
        }
        int port;
        try (ServerSocket sock = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
            port = sock.getLocalPort();
        }
        ByteBuffer b = input();
        put(b, base + "config.json");
        put(b, devices.getPath());
        put(b, base + "filter.json");
        put(b, dir.getPath());
        b.putShort((short) port).put((byte) 0);
        put(b, "");
        if (!"running".equals(string(run(3, b)))) {
            throw new IOException("init");
        }
        ready = true;
        Log.i("PurpleRead", "in-process FqCore ready");
    }

    public static JSONObject get(Context c, String path) throws Exception {
        return get(c, path, 25000);
    }

    public static JSONObject get(Context c, String path, long timeoutMs) throws Exception {
        if (path.length() > 3500) {
            throw new IllegalStateException("提示：搜索词太长。");
        }
        init(c);
        ByteBuffer b = input();
        int q = path.indexOf('?');
        put(b, UUID.randomUUID().toString());
        put(b, "GET");
        put(b, "/api/v1/" + (q < 0 ? path : path.substring(0, q)));
        put(b, q < 0 ? "" : path.substring(q + 1));
        b.putInt(0).putLong(timeoutMs);
        ByteBuffer r = run(4, b);
        int status = r.getShort() & 65535;
        string(r);
        if (status == 401 || status == 403) {
            throw new IllegalStateException("提示：本章需要阅读权限。");
        }
        if (status != 200) {
            throw new IllegalStateException("提示：番茄接口暂时不可用（" + status + "）。");
        }
        String bodyText = string(r);
        JSONObject o = new JSONObject(bodyText);
        if (o.has("code") && o.optInt("code", -1) != 0) {
            Log.w("PurpleRead", "FqCore non-zero for " + path + " -> " + bodyText.substring(0, Math.min(240, bodyText.length())));
            throw new IllegalStateException("提示：没有取得可用内容，请检查手表网络或稍后重试。");
        }
        if (!o.has("code") && o.has("error") && !o.has("images") && !o.has("data") && !o.has("search_tabs")) {
            Log.w("PurpleRead", "FqCore error for " + path + " -> " + bodyText.substring(0, Math.min(240, bodyText.length())));
            throw new IllegalStateException("提示：没有取得可用内容，请检查手表网络或稍后重试。");
        }
        return o;
    }
}
