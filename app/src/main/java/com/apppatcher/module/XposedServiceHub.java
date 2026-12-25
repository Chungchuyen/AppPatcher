package com.apppatcher.module;

import java.util.concurrent.CopyOnWriteArrayList;

import io.github.libxposed.service.XposedService;
import io.github.libxposed.service.XposedServiceHelper;

/**
 * Điểm đăng ký XposedService duy nhất của AppPatcher.
 *
 * XposedServiceHelper chỉ giữ một listener tĩnh: nếu Facebook và Zalo
 * cùng tự đăng ký, chúng sẽ ghi đè nhau và chỉ một phần nhận được kết nối
 * (đúng lỗi đã gặp khi gộp ColorOS Plus). Hub này đăng ký một lần rồi phát lại
 * cho mọi phần của app.
 */
public final class XposedServiceHub {

    public interface Listener {
        void onServiceBind(XposedService service);

        void onServiceDied(XposedService service);
    }

    private static final CopyOnWriteArrayList<Listener> LISTENERS = new CopyOnWriteArrayList<>();
    private static volatile XposedService service;
    private static volatile boolean registered;

    private XposedServiceHub() {
    }

    /** Gọi một lần từ Application.onCreate. */
    public static synchronized void register() {
        if (registered) return;
        registered = true;
        XposedServiceHelper.registerListener(new XposedServiceHelper.OnServiceListener() {
            @Override
            public void onServiceBind(XposedService bound) {
                service = bound;
                for (Listener listener : LISTENERS) {
                    try {
                        listener.onServiceBind(bound);
                    } catch (Throwable ignored) {
                    }
                }
            }

            @Override
            public void onServiceDied(XposedService dead) {
                if (service == dead) service = null;
                for (Listener listener : LISTENERS) {
                    try {
                        listener.onServiceDied(dead);
                    } catch (Throwable ignored) {
                    }
                }
            }
        });
    }

    /**
     * Thêm listener; nếu service đã kết nối thì gọi onServiceBind ngay
     * (trên luồng hiện tại) để màn hình mở sau vẫn nhận được trạng thái.
     */
    public static void addListener(Listener listener) {
        if (listener == null) return;
        LISTENERS.addIfAbsent(listener);
        XposedService current = service;
        if (current != null) {
            try {
                listener.onServiceBind(current);
            } catch (Throwable ignored) {
            }
        }
    }

    public static void removeListener(Listener listener) {
        LISTENERS.remove(listener);
    }

    public static XposedService currentService() {
        return service;
    }

    public static boolean isBound() {
        return service != null;
    }
}
