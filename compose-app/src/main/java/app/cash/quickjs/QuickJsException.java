package app.cash.quickjs;

public class QuickJsException extends RuntimeException {
    public QuickJsException(String message) {
        super(message);
    }

    public QuickJsException(String message, String jsStack) {
        super(message + (jsStack == null || jsStack.isEmpty() ? "" : "\n" + jsStack));
    }
}
