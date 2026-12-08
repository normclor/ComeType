#include <jni.h>
#include <mutex>
#include <string>
#include <vector>

#include "mozc_core_engine.h"

namespace {

std::mutex g_mutex;
antigravity::mozc::MozcCoreEngine g_engine;

jobjectArray toCandidateArray(JNIEnv* env, const antigravity::mozc::MozcState& st) {
    // Index 0 = composingDisplay, Index 1..N = candidates
    jclass strCls = env->FindClass("java/lang/String");
    jsize len = static_cast<jsize>(1 + st.candidates.size());
    jobjectArray arr = env->NewObjectArray(len, strCls, nullptr);
    env->SetObjectArrayElement(arr, 0, env->NewStringUTF(st.composingDisplay.c_str()));
    for (size_t i = 0; i < st.candidates.size(); ++i) {
        env->SetObjectArrayElement(arr, static_cast<jsize>(i + 1), env->NewStringUTF(st.candidates[i].c_str()));
    }
    return arr;
}

} // namespace

extern "C" {

JNIEXPORT void JNICALL
Java_com_antigravity_ime_normal_mozc_NativeMozcBackend_nativeInit(
    JNIEnv* env, jobject, jstring historyPath
) {
    const char* raw = env->GetStringUTFChars(historyPath, nullptr);
    std::string path = raw ? raw : "";
    if (raw) env->ReleaseStringUTFChars(historyPath, raw);
    std::lock_guard<std::mutex> lock(g_mutex);
    g_engine.initialize(path);
}

JNIEXPORT void JNICALL
Java_com_antigravity_ime_normal_mozc_NativeMozcBackend_nativeSetJapaneseMode(
    JNIEnv*, jobject, jboolean isJapanese
) {
    std::lock_guard<std::mutex> lock(g_mutex);
    g_engine.setJapaneseMode(isJapanese == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_antigravity_ime_normal_mozc_NativeMozcBackend_nativeSetLearningEnabled(
    JNIEnv*, jobject, jboolean enabled
) {
    std::lock_guard<std::mutex> lock(g_mutex);
    g_engine.setLearningEnabled(enabled == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_antigravity_ime_normal_mozc_NativeMozcBackend_nativeClearHistory(
    JNIEnv*, jobject
) {
    std::lock_guard<std::mutex> lock(g_mutex);
    g_engine.clearHistory();
}

JNIEXPORT void JNICALL
Java_com_antigravity_ime_normal_mozc_NativeMozcBackend_nativeReloadUserDictionary(
    JNIEnv* env, jobject, jobjectArray readings, jobjectArray words, jobjectArray poses
) {
    jsize n = env->GetArrayLength(readings);
    std::vector<antigravity::mozc::DictEntry> entries;
    entries.reserve(static_cast<size_t>(n));
    for (jsize i = 0; i < n; ++i) {
        auto rObj = static_cast<jstring>(env->GetObjectArrayElement(readings, i));
        auto wObj = static_cast<jstring>(env->GetObjectArrayElement(words, i));
        auto pObj = static_cast<jstring>(env->GetObjectArrayElement(poses, i));
        const char* r = rObj ? env->GetStringUTFChars(rObj, nullptr) : "";
        const char* w = wObj ? env->GetStringUTFChars(wObj, nullptr) : "";
        const char* p = pObj ? env->GetStringUTFChars(pObj, nullptr) : "";
        entries.push_back({r ? r : "", w ? w : "", p ? p : "", 0});
        if (rObj && r) env->ReleaseStringUTFChars(rObj, r);
        if (wObj && w) env->ReleaseStringUTFChars(wObj, w);
        if (pObj && p) env->ReleaseStringUTFChars(pObj, p);
        if (rObj) env->DeleteLocalRef(rObj);
        if (wObj) env->DeleteLocalRef(wObj);
        if (pObj) env->DeleteLocalRef(pObj);
    }
    std::lock_guard<std::mutex> lock(g_mutex);
    g_engine.reloadUserDictionary(entries);
}

JNIEXPORT void JNICALL
Java_com_antigravity_ime_normal_mozc_NativeMozcBackend_nativeLoadSystemDictionaries(
    JNIEnv* env, jobject, jstring jpTsv, jstring enTsv
) {
    const char* rawJp = jpTsv ? env->GetStringUTFChars(jpTsv, nullptr) : nullptr;
    const char* rawEn = enTsv ? env->GetStringUTFChars(enTsv, nullptr) : nullptr;
    std::string jp = rawJp ? rawJp : "";
    std::string en = rawEn ? rawEn : "";
    if (jpTsv && rawJp) env->ReleaseStringUTFChars(jpTsv, rawJp);
    if (enTsv && rawEn) env->ReleaseStringUTFChars(enTsv, rawEn);
    std::lock_guard<std::mutex> lock(g_mutex);
    g_engine.loadSystemDictionaries(jp, en);
}

JNIEXPORT jobjectArray JNICALL
Java_com_antigravity_ime_normal_mozc_NativeMozcBackend_nativeInputChar(
    JNIEnv* env, jobject, jchar ch
) {
    std::lock_guard<std::mutex> lock(g_mutex);
    auto st = g_engine.inputChar(static_cast<char>(ch & 0x7F));
    return toCandidateArray(env, st);
}

JNIEXPORT jobjectArray JNICALL
Java_com_antigravity_ime_normal_mozc_NativeMozcBackend_nativeBackspace(
    JNIEnv* env, jobject
) {
    std::lock_guard<std::mutex> lock(g_mutex);
    auto st = g_engine.backspace();
    return toCandidateArray(env, st);
}

JNIEXPORT jstring JNICALL
Java_com_antigravity_ime_normal_mozc_NativeMozcBackend_nativeCommitCandidate(
    JNIEnv* env, jobject, jint index
) {
    std::lock_guard<std::mutex> lock(g_mutex);
    std::string out = g_engine.commitCandidate(static_cast<int>(index));
    return env->NewStringUTF(out.c_str());
}

JNIEXPORT jstring JNICALL
Java_com_antigravity_ime_normal_mozc_NativeMozcBackend_nativeCommitRawComposing(
    JNIEnv* env, jobject
) {
    std::lock_guard<std::mutex> lock(g_mutex);
    std::string out = g_engine.commitRawComposing();
    return env->NewStringUTF(out.c_str());
}

JNIEXPORT void JNICALL
Java_com_antigravity_ime_normal_mozc_NativeMozcBackend_nativeReset(
    JNIEnv*, jobject
) {
    std::lock_guard<std::mutex> lock(g_mutex);
    g_engine.reset();
}

} // extern "C"
