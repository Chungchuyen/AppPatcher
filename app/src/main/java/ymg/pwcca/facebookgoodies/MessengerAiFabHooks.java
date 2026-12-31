/*
 * Phần Messenger lấy từ FacebookGoodies của YMGPwcca
 * (https://github.com/YMGPwcca/FacebookGoodies), giấy phép Apache-2.0.
 * Bản quyền thuộc tác giả gốc; xem LICENSE-FacebookGoodies.txt ở thư mục gốc
 * project. Đã sửa để chạy trên libxposed API 102 của AppPatcher (lớp đệm
 * de.robv.android.xposed) và đọc cài đặt từ remote preferences thay cho
 * ContentProvider của bản gốc.
 */
package ymg.pwcca.facebookgoodies;

import android.content.Context;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;

final class MessengerAiFabHooks {
    private MessengerAiFabHooks() { }

    static int install(ClassLoader loader, MessengerBuild build) throws ReflectiveOperationException {
        String componentName;
        String contextName;
        String resultName;
        if (build.is588()) {
            componentName = MessengerHostBindings.type588(build, "X.6rC");
            contextName = MessengerHostBindings.type588(build, "X.28I");
            resultName = MessengerHostBindings.type588(build, "X.1Fd");
        } else if (build == MessengerBuild.MESSENGER_585 || build.is586()) {
            componentName = MessengerHostBindings.typeName(build, "X.75Q");
            contextName = MessengerHostBindings.typeName(build, "X.2ED");
            resultName = MessengerHostBindings.typeName(build, "X.1IG");
        } else {
            componentName = "X.6if";
            contextName = "X.2DF";
            resultName = "X.1J7";
        }
        Class<?> component = Class.forName(componentName, false, loader);
        Class<?> context = Class.forName(contextName, false, loader);
        Method render = component.getDeclaredMethod("render", context);
        if (render.getReturnType() != Class.forName(resultName, false, loader))
            throw new NoSuchMethodException("Messenger AI FAB render contract changed");
        // T1: cài FAB trước và cách ly tab AI 590 — tab hỏng không được
        // kéo theo FAB, số hook trả về là số thật đã cài.
        XposedBridge.hookMethod(render, new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam param) {
                param.setResult(null);
            }
        });
        int installed = 1;
        if (build == MessengerBuild.MESSENGER_590 || build == MessengerBuild.MESSENGER_591) {
            try {
                installInboxTab(loader, build);
                installed++;
            } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
                de.robv.android.xposed.XposedBridge.log(
                        "FacebookGoodies: Messenger AI tab hook unavailable: "
                                + failure.getClass().getSimpleName());
            }
        }
        return installed;
    }

    private static void installInboxTab(ClassLoader loader, MessengerBuild build)
            throws ReflectiveOperationException {
        String tabsName = build == MessengerBuild.MESSENGER_591
                ? Messenger591Bindings.aiTabsName() : "X.1tf";
        String providerName = build == MessengerBuild.MESSENGER_591
                ? Messenger591Bindings.aiProviderName() : "X.1tK";
        String tabTypeName = build == MessengerBuild.MESSENGER_591
                ? Messenger591Bindings.aiTabTypeName() : "X.1rr";
        Class<?> tabs = Class.forName(tabsName, false, loader);
        Class<?> provider = Class.forName(providerName, false, loader);
        Class<?> session = Class.forName("com.facebook.auth.usersession.FbUserSession", false, loader);
        Class<?> tabType = Class.forName(tabTypeName, false, loader);
        Object ai = null;
        Object[] types = tabType.getEnumConstants();
        if (types != null) {
            for (Object type : types) if ("AI".equals(((Enum<?>) type).name())) ai = type;
        }
        if (ai == null) throw new NoSuchFieldException("Messenger AI tab type changed");
        Object aiTab = ai;
        Constructor<?> copy = tabs.getDeclaredConstructor(List.class, List.class);
        copy.setAccessible(true);
        Field primary = tabs.getDeclaredField("A00");
        primary.setAccessible(true);
        Field secondary = tabs.getDeclaredField("A01");
        secondary.setAccessible(true);
        String configurationName = build == MessengerBuild.MESSENGER_591
                ? Messenger591Bindings.methodName(provider.getName(), "A02") : "A02";
        Method configuration = provider.getDeclaredMethod(configurationName, Context.class, session);
        configuration.setAccessible(true);
        if (configuration.getReturnType() != tabs || primary.getType() != List.class
                || secondary.getType() != List.class)
            throw new NoSuchMethodException("Messenger inbox tab configuration changed");
        XposedBridge.hookMethod(configuration, new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam param) throws ReflectiveOperationException {
                Object result = param.getResult();
                if (param.hasThrowable() || result == null) return;
                List<?> visible = (List<?>) primary.get(result);
                List<?> other = (List<?>) secondary.get(result);
                if (visible == null || other == null) return;
                List<?> filteredVisible = FilterPolicy.partition(visible, value -> value == aiTab);
                List<?> filteredOther = FilterPolicy.partition(other, value -> value == aiTab);
                if (filteredVisible != visible || filteredOther != other)
                    param.setResult(copy.newInstance(filteredVisible, filteredOther));
            }
        });
    }
}
