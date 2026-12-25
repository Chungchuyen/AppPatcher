package de.robv.android.xposed;

import java.lang.reflect.Member;
import java.util.HashMap;
import java.util.Map;

/** Lớp đệm tối thiểu của Xposed API cũ (82) trên libxposed API 102, chỉ đủ
 *  cho phần Messenger lấy từ FacebookGoodies. Không phải API đầy đủ. */
public abstract class XC_MethodHook {
    protected void beforeHookedMethod(MethodHookParam param) throws Throwable {}
    protected void afterHookedMethod(MethodHookParam param) throws Throwable {}

    public static final class MethodHookParam {
        public Member method;
        public Object thisObject;
        public Object[] args;
        private Object result;
        private Throwable throwable;
        private boolean returnEarly;
        private Map<String, Object> extras;
        public Object getResult() { return result; }
        public void setResult(Object result) {
            this.result = result; this.throwable = null; this.returnEarly = true;
        }
        public Throwable getThrowable() { return throwable; }
        public boolean hasThrowable() { return throwable != null; }
        public void setThrowable(Throwable throwable) {
            this.throwable = throwable; this.result = null; this.returnEarly = true;
        }
        boolean isReturnEarly() { return returnEarly; }
        void restoreInternal(Object r, Throwable t, boolean early) {
            result = r; throwable = t; returnEarly = early;
        }
        void setResultInternal(Object result) { this.result = result; }
        void setThrowableInternal(Throwable throwable) { this.throwable = throwable; }
        public void setObjectExtra(String key, Object value) {
            if (extras == null) extras = new HashMap<>();
            extras.put(key, value);
        }
        public Object getObjectExtra(String key) {
            return extras == null ? null : extras.get(key);
        }
    }

    public static final class Unhook {
        private final io.github.libxposed.api.XposedInterface.HookHandle handle;
        Unhook(io.github.libxposed.api.XposedInterface.HookHandle handle) { this.handle = handle; }
        public void unhook() { if (handle != null) handle.unhook(); }
    }
}
