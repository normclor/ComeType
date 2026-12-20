#include <jni.h>
#include <mutex>
#include <string>
#include <vector>

#include "mozc_core_engine.h"

namespace {

std::mutex g_mutex;
antigravity::mozc::MozcCoreEngine g_engine;

jstring utf8ToJstring(JNIEnv* env, const std::string& utf8) {
    std::vector<jchar> u16;
    u16.reserve(utf8.size());
    size_t i = 0;
    while (i < utf8.size()) {
        unsigned char b0 = static_cast<unsigned char>(utf8[i]);
        uint32_t cp = 0xFFFD;
        size_t clen = 1;
        if (b0 < 0x80) {
            cp = b0;
        } else if ((b0 & 0xE0) == 0xC0 && i + 1 < utf8.size()) {
            cp = ((b0 & 0x1F) << 6) | (static_cast<unsigned char>(utf8[i + 1]) & 0x3F);
            clen = 2;
        } else if ((b0 & 0xF0) == 0xE0 && i + 2 < utf8.size()) {
            cp = ((b0 & 0x0F) << 12) |
                 ((static_cast<unsigned char>(utf8[i + 1]) & 0x3F) << 6) |
                 (static_cast<unsigned char>(utf8[i + 2]) & 0x3F);
            clen = 3;
        } else if ((b0 & 0xF8) == 0xF0 && i + 3 < utf8.size()) {
            cp = ((b0 & 0x07) << 18) |
                 ((static_cast<unsigned char>(utf8[i + 1]) & 0x3F) << 12) |
                 ((static_cast<unsigned char>(utf8[i + 2]) & 0x3F) << 6) |
                 (static_cast<unsigned char>(utf8[i + 3]) & 0x3F);
            clen = 4;
        }
        i += clen;
        if (cp <= 0xFFFF) {
            u16.push_back(static_cast<jchar>(cp));
        } else {
            cp -= 0x10000;
            u16.push_back(static_cast<jchar>(0xD800 + (cp >> 10)));
            u16.push_back(static_cast<jchar>(0xDC00 + (cp & 0x3FF)));
        }
    }
    return env->NewString(u16.data(), static_cast<jsize>(u16.size()));
}

jobjectArray toCandidateArray(JNIEnv* env, const antigravity::mozc::MozcState& st) {
    // Index 0 = composingDisplay, Index 1..N = candidates
    jclass strCls = env->FindClass("java/lang/String");
    jsize len = static_cast<jsize>(1 + st.candidates.size());
    jobjectArray arr = env->NewObjectArray(len, strCls, nullptr);
    env->SetObjectArrayElement(arr, 0, utf8ToJstring(env, st.composingDisplay));
    for (size_t i = 0; i < st.candidates.size(); ++i) {
        env->SetObjectArrayElement(arr, static_cast<jsize>(i + 1), utf8ToJstring(env, st.candidates[i].text));
    }
    return arr;
}

jobjectArray toCommitResultArray(JNIEnv* env, const antigravity::mozc::MozcCommitResult& res) {
    // Index 0 = committedText, Index 1 = isZeroQuery("1"/"0"), Index 2 = nextComposing, Index 3..N = nextCandidates
    jclass strCls = env->FindClass("java/lang/String");
    jsize len = static_cast<jsize>(3 + res.nextState.candidates.size());
    jobjectArray arr = env->NewObjectArray(len, strCls, nullptr);
    env->SetObjectArrayElement(arr, 0, utf8ToJstring(env, res.committedText));
    env->SetObjectArrayElement(arr, 1, utf8ToJstring(env, res.isZeroQuery ? "1" : "0"));
    env->SetObjectArrayElement(arr, 2, utf8ToJstring(env, res.nextState.composingDisplay));
    for (size_t i = 0; i < res.nextState.candidates.size(); ++i) {
        env->SetObjectArrayElement(arr, static_cast<jsize>(i + 3), utf8ToJstring(env, res.nextState.candidates[i].text));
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
    try {
        const char* rawJp = jpTsv ? env->GetStringUTFChars(jpTsv, nullptr) : nullptr;
        const char* rawEn = enTsv ? env->GetStringUTFChars(enTsv, nullptr) : nullptr;
        std::string jp = rawJp ? rawJp : "";
        std::string en = rawEn ? rawEn : "";
        if (jpTsv && rawJp) env->ReleaseStringUTFChars(jpTsv, rawJp);
        if (enTsv && rawEn) env->ReleaseStringUTFChars(enTsv, rawEn);
        std::lock_guard<std::mutex> lock(g_mutex);
        g_engine.loadSystemDictionaries(jp, en);
    } catch (...) {
    }
}

JNIEXPORT void JNICALL
Java_com_antigravity_ime_normal_mozc_NativeMozcBackend_nativeLoadSystemDictionariesWithFiles(
    JNIEnv* env, jobject, jstring baseJpTsv, jstring enTsv, jobjectArray extraPaths
) {
    try {
        const char* rawJp = baseJpTsv ? env->GetStringUTFChars(baseJpTsv, nullptr) : nullptr;
        const char* rawEn = enTsv ? env->GetStringUTFChars(enTsv, nullptr) : nullptr;
        std::string jp = rawJp ? rawJp : "";
        std::string en = rawEn ? rawEn : "";
        if (baseJpTsv && rawJp) env->ReleaseStringUTFChars(baseJpTsv, rawJp);
        if (enTsv && rawEn) env->ReleaseStringUTFChars(enTsv, rawEn);

        std::vector<std::string> paths;
        if (extraPaths != nullptr) {
            jsize n = env->GetArrayLength(extraPaths);
            paths.reserve(static_cast<size_t>(n));
            for (jsize i = 0; i < n; ++i) {
                auto pObj = static_cast<jstring>(env->GetObjectArrayElement(extraPaths, i));
                if (pObj != nullptr) {
                    const char* p = env->GetStringUTFChars(pObj, nullptr);
                    if (p != nullptr) {
                        paths.emplace_back(p);
                        env->ReleaseStringUTFChars(pObj, p);
                    }
                    env->DeleteLocalRef(pObj);
                }
            }
        }
        std::lock_guard<std::mutex> lock(g_mutex);
        g_engine.loadSystemDictionariesFromFiles(jp, en, paths);
    } catch (...) {
    }
}

JNIEXPORT jboolean JNICALL
Java_com_antigravity_ime_normal_mozc_NativeMozcBackend_nativeLoadBinaryAssets(
    JNIEnv* env, jobject,
    jbyteArray lexZ, jbyteArray connZ, jbyteArray auxZ,
    jstring enTsv, jobjectArray extraPaths
) {
    try {
        jsize lexLen = env->GetArrayLength(lexZ);
        jsize connLen = env->GetArrayLength(connZ);
        jsize auxLen = env->GetArrayLength(auxZ);
        jbyte* lexPtr = env->GetByteArrayElements(lexZ, nullptr);
        jbyte* connPtr = env->GetByteArrayElements(connZ, nullptr);
        jbyte* auxPtr = env->GetByteArrayElements(auxZ, nullptr);

        const char* rawEn = enTsv ? env->GetStringUTFChars(enTsv, nullptr) : nullptr;
        std::string en = rawEn ? rawEn : "";
        if (enTsv && rawEn) env->ReleaseStringUTFChars(enTsv, rawEn);

        std::vector<std::string> paths;
        if (extraPaths != nullptr) {
            jsize n = env->GetArrayLength(extraPaths);
            paths.reserve(static_cast<size_t>(n));
            for (jsize i = 0; i < n; ++i) {
                auto pObj = static_cast<jstring>(env->GetObjectArrayElement(extraPaths, i));
                if (pObj != nullptr) {
                    const char* p = env->GetStringUTFChars(pObj, nullptr);
                    if (p != nullptr) {
                        paths.emplace_back(p);
                        env->ReleaseStringUTFChars(pObj, p);
                    }
                    env->DeleteLocalRef(pObj);
                }
            }
        }

        bool ok = false;
        {
            std::lock_guard<std::mutex> lock(g_mutex);
            ok = g_engine.loadBinaryAssets(
                reinterpret_cast<const uint8_t*>(lexPtr), static_cast<size_t>(lexLen),
                reinterpret_cast<const uint8_t*>(connPtr), static_cast<size_t>(connLen),
                reinterpret_cast<const uint8_t*>(auxPtr), static_cast<size_t>(auxLen),
                en, paths
            );
        }

        env->ReleaseByteArrayElements(lexZ, lexPtr, JNI_ABORT);
        env->ReleaseByteArrayElements(connZ, connPtr, JNI_ABORT);
        env->ReleaseByteArrayElements(auxZ, auxPtr, JNI_ABORT);
        return ok ? JNI_TRUE : JNI_FALSE;
    } catch (...) {
        return JNI_FALSE;
    }
}

JNIEXPORT jobjectArray JNICALL
Java_com_antigravity_ime_normal_mozc_NativeMozcBackend_nativeInputChar(
    JNIEnv* env, jobject, jchar ch
) {
    try {
        std::lock_guard<std::mutex> lock(g_mutex);
        auto st = g_engine.inputChar(static_cast<char>(ch & 0x7F));
        return toCandidateArray(env, st);
    } catch (...) {
        return toCandidateArray(env, antigravity::mozc::MozcState{});
    }
}

JNIEXPORT jobjectArray JNICALL
Java_com_antigravity_ime_normal_mozc_NativeMozcBackend_nativeInputText(
    JNIEnv* env, jobject, jstring text
) {
    try {
        const char* raw = text ? env->GetStringUTFChars(text, nullptr) : nullptr;
        std::string utf8 = raw ? raw : "";
        if (text && raw) env->ReleaseStringUTFChars(text, raw);
        std::lock_guard<std::mutex> lock(g_mutex);
        auto st = g_engine.inputText(utf8);
        return toCandidateArray(env, st);
    } catch (...) {
        return toCandidateArray(env, antigravity::mozc::MozcState{});
    }
}

JNIEXPORT jobjectArray JNICALL
Java_com_antigravity_ime_normal_mozc_NativeMozcBackend_nativeBackspace(
    JNIEnv* env, jobject
) {
    try {
        std::lock_guard<std::mutex> lock(g_mutex);
        auto st = g_engine.backspace();
        return toCandidateArray(env, st);
    } catch (...) {
        return toCandidateArray(env, antigravity::mozc::MozcState{});
    }
}

JNIEXPORT jstring JNICALL
Java_com_antigravity_ime_normal_mozc_NativeMozcBackend_nativeCommitCandidate(
    JNIEnv* env, jobject, jint index
) {
    try {
        std::lock_guard<std::mutex> lock(g_mutex);
        std::string out = g_engine.commitCandidate(static_cast<int>(index));
        return utf8ToJstring(env, out);
    } catch (...) {
        return utf8ToJstring(env, "");
    }
}

JNIEXPORT jobjectArray JNICALL
Java_com_antigravity_ime_normal_mozc_NativeMozcBackend_nativeCommitCandidateAndContinue(
    JNIEnv* env, jobject, jint index
) {
    try {
        std::lock_guard<std::mutex> lock(g_mutex);
        auto res = g_engine.commitCandidateAndContinue(static_cast<int>(index));
        return toCommitResultArray(env, res);
    } catch (...) {
        return toCommitResultArray(env, antigravity::mozc::MozcCommitResult{});
    }
}

JNIEXPORT jobjectArray JNICALL
Java_com_antigravity_ime_normal_mozc_NativeMozcBackend_nativeGetZeroQueryState(
    JNIEnv* env, jobject, jstring prevCommitted
) {
    try {
        const char* raw = prevCommitted ? env->GetStringUTFChars(prevCommitted, nullptr) : nullptr;
        std::string prev = raw ? raw : "";
        if (prevCommitted && raw) env->ReleaseStringUTFChars(prevCommitted, raw);
        std::lock_guard<std::mutex> lock(g_mutex);
        auto st = g_engine.getZeroQueryState(prev);
        return toCandidateArray(env, st);
    } catch (...) {
        return toCandidateArray(env, antigravity::mozc::MozcState{});
    }
}

JNIEXPORT jstring JNICALL
Java_com_antigravity_ime_normal_mozc_NativeMozcBackend_nativeCommitRawComposing(
    JNIEnv* env, jobject
) {
    try {
        std::lock_guard<std::mutex> lock(g_mutex);
        std::string out = g_engine.commitRawComposing();
        return utf8ToJstring(env, out);
    } catch (...) {
        return utf8ToJstring(env, "");
    }
}

JNIEXPORT void JNICALL
Java_com_antigravity_ime_normal_mozc_NativeMozcBackend_nativeReset(
    JNIEnv*, jobject
) {
    try {
        std::lock_guard<std::mutex> lock(g_mutex);
        g_engine.reset();
    } catch (...) {
    }
}

JNIEXPORT void JNICALL
Java_com_antigravity_ime_normal_mozc_NativeMozcBackend_nativeRemoveHistoryEntry(
    JNIEnv* env, jobject, jstring reading, jstring word
) {
    try {
        const char* rRaw = reading ? env->GetStringUTFChars(reading, nullptr) : nullptr;
        const char* wRaw = word ? env->GetStringUTFChars(word, nullptr) : nullptr;
        std::string r = rRaw ? rRaw : "";
        std::string w = wRaw ? wRaw : "";
        if (reading && rRaw) env->ReleaseStringUTFChars(reading, rRaw);
        if (word && wRaw) env->ReleaseStringUTFChars(word, wRaw);
        std::lock_guard<std::mutex> lock(g_mutex);
        g_engine.removeHistoryEntry(r, w);
    } catch (...) {
    }
}

} // extern "C"
