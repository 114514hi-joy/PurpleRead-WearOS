package app.cash.quickjs;

import java.io.Closeable;
import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Minimal JNI wrapper matching the exact native method signatures of libquickjs.so
 * (app.cash.quickjs.QuickJs).
 */
public final class QuickJs implements Closeable {
    static {
        System.loadLibrary("quickjs");
    }

    private long context;

    private QuickJs(long context) {
        this.context = context;
    }

    public static QuickJs create() {
        long ctx = createContext();
        if (ctx == 0) {
            throw new OutOfMemoryError("Cannot create QuickJS context");
        }
        return new QuickJs(ctx);
    }

    public Object evaluate(String script, String fileName) {
        return evaluate(context, script, fileName);
    }

    public Object evaluate(String script) {
        return evaluate(context, script, "?");
    }

    public <T> void set(String name, Class<T> type, T object) {
        if (!type.isInterface()) {
            throw new IllegalArgumentException("Only interfaces can be bound: " + type);
        }
        Map<String, Method> methods = new LinkedHashMap<>();
        for (Method m : type.getMethods()) {
            if (methods.put(m.getName(), m) != null) {
                throw new IllegalArgumentException("Overloaded method not supported: " + m.getName());
            }
        }
        set(context, name, object, methods.values().toArray());
    }

    @Override
    public synchronized void close() {
        if (context != 0) {
            long toClose = context;
            context = 0;
            destroyContext(toClose);
        }
    }

    private static native long createContext();
    private native void destroyContext(long context);
    private native Object evaluate(long context, String script, String fileName);
    private native void set(long context, String name, Object object, Object[] methods);
}
