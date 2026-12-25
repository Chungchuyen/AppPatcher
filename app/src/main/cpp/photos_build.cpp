// Ghi android.os.Build.* static final bằng JNI cho module Google Photos.
// Android 17/ART chặn Field.set trên public static final của Build
// (IllegalAccessException) và reflection gỡ final/VarHandle/Unsafe đều
// bị hidden-API chặn trên ColorOS 17 (chẩn đoán v1.2.7: 0/6 trường).
// SetStaticObjectField ở tầng JNI không qua kiểm tra final của reflection;
// Pixelify Infinity dùng đúng lớp dự phòng JNI này trên Android 17.
// Chỉ nạp trong tiến trình Google Photos.
#include <jni.h>
#include <cstring>

extern "C" JNIEXPORT jint JNICALL
Java_com_kinginu_pixelmask_PhotosModule_nativeSpoofBuild(
        JNIEnv* env, jclass, jobjectArray names, jobjectArray values) {
    jclass build = env->FindClass("android/os/Build");
    if (build == nullptr) {
        if (env->ExceptionCheck()) env->ExceptionClear();
        return -1;
    }
    jsize count = env->GetArrayLength(names);
    jint ok = 0;
    for (jsize i = 0; i < count; i++) {
        auto name = static_cast<jstring>(env->GetObjectArrayElement(names, i));
        auto value = static_cast<jstring>(env->GetObjectArrayElement(values, i));
        if (name == nullptr || value == nullptr) continue;
        const char* fieldName = env->GetStringUTFChars(name, nullptr);
        if (fieldName == nullptr) {
            if (env->ExceptionCheck()) env->ExceptionClear();
            continue;
        }
        jfieldID field = env->GetStaticFieldID(build, fieldName, "Ljava/lang/String;");
        env->ReleaseStringUTFChars(name, fieldName);
        if (field == nullptr) {
            if (env->ExceptionCheck()) env->ExceptionClear();
            continue;
        }
        env->SetStaticObjectField(build, field, value);
        if (env->ExceptionCheck()) {
            env->ExceptionClear();
            continue;
        }
        auto seen = static_cast<jstring>(env->GetStaticObjectField(build, field));
        if (env->ExceptionCheck()) {
            env->ExceptionClear();
            continue;
        }
        if (seen != nullptr) {
            const char* seenChars = env->GetStringUTFChars(seen, nullptr);
            const char* valueChars = env->GetStringUTFChars(value, nullptr);
            if (seenChars != nullptr && valueChars != nullptr
                    && std::strcmp(seenChars, valueChars) == 0) {
                ok++;
            }
            if (seenChars != nullptr) env->ReleaseStringUTFChars(seen, seenChars);
            if (valueChars != nullptr) env->ReleaseStringUTFChars(value, valueChars);
            if (env->ExceptionCheck()) env->ExceptionClear();
        }
    }
    return ok;
}
