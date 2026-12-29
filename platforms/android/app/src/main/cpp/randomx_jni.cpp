// JNI bridge: RandomX light-mode hashing for XMR Forge (education miner).
// One shared cache (256 MB) per seed; one VM per mining thread.
// All entry points are exception-guarded: a native allocation failure must
// return an error to Kotlin, never abort the process (silent app exit).
#include <jni.h>
#include <cstring>
#include <exception>
#include <mutex>
#include <string>
#include <vector>
#include "randomx.h"

static randomx_cache* g_cache = nullptr;
static randomx_flags g_flags = RANDOMX_FLAG_DEFAULT;
static std::vector<unsigned char> g_seed;
static std::mutex g_mutex;
static std::string g_last_error = "none";

static randomx_flags lightFlags() {
    randomx_flags flags = randomx_get_flags();
    // Light mode: no FULL_MEM (2 GB dataset would kill low-end phones).
    return static_cast<randomx_flags>(flags & ~RANDOMX_FLAG_FULL_MEM);
}

extern "C" {

JNIEXPORT jstring JNICALL
Java_com_xmrforge_miner_RandomXBridge_nativeLastError(JNIEnv* env, jobject) {
    return env->NewStringUTF(g_last_error.c_str());
}

JNIEXPORT jboolean JNICALL
Java_com_xmrforge_miner_RandomXBridge_nativeInitCache(JNIEnv* env, jobject, jbyteArray seed) {
    std::lock_guard<std::mutex> lock(g_mutex);
    try {
        jsize len = env->GetArrayLength(seed);
        std::vector<unsigned char> seedBytes(len);
        env->GetByteArrayRegion(seed, 0, len, reinterpret_cast<jbyte*>(seedBytes.data()));
        if (g_cache && seedBytes == g_seed) return JNI_TRUE;
        if (!g_cache) {
            // Try best flags first, then fall back: no JIT (exec-memory may be
            // blocked on some OEM Android 9 builds), then soft AES interpreter.
            randomx_flags base = lightFlags();
            randomx_flags attempts[3] = {
                base,
                static_cast<randomx_flags>(base & ~RANDOMX_FLAG_JIT),
                static_cast<randomx_flags>(base & ~RANDOMX_FLAG_JIT & ~RANDOMX_FLAG_HARD_AES),
            };
            for (int i = 0; i < 3 && !g_cache; i++) {
                try {
                    g_cache = randomx_alloc_cache(attempts[i]);
                    if (g_cache) g_flags = attempts[i];
                } catch (const std::exception& e) {
                    g_last_error = std::string("alloc_cache attempt ") + std::to_string(i) + ": " + e.what();
                    g_cache = nullptr;
                }
            }
            if (!g_cache) {
                if (g_last_error == "none") g_last_error = "alloc_cache returned null (out of memory?)";
                return JNI_FALSE;
            }
        }
        randomx_init_cache(g_cache, seedBytes.data(), seedBytes.size());
        g_seed = seedBytes;
        g_last_error = "none";
        return JNI_TRUE;
    } catch (const std::exception& e) {
        g_last_error = std::string("initCache: ") + e.what();
        return JNI_FALSE;
    } catch (...) {
        g_last_error = "initCache: unknown native exception";
        return JNI_FALSE;
    }
}

JNIEXPORT jlong JNICALL
Java_com_xmrforge_miner_RandomXBridge_nativeCreateVm(JNIEnv*, jobject) {
    std::lock_guard<std::mutex> lock(g_mutex);
    if (!g_cache) { g_last_error = "createVm before cache init"; return 0; }
    try {
        randomx_vm* vm = randomx_create_vm(g_flags, g_cache, nullptr);
        if (!vm) {
            // Retry without JIT if VM creation failed (exec-memory restrictions).
            randomx_flags fallback =
                static_cast<randomx_flags>(g_flags & ~RANDOMX_FLAG_JIT & ~RANDOMX_FLAG_HARD_AES);
            vm = randomx_create_vm(fallback, g_cache, nullptr);
            if (vm) g_flags = fallback;
        }
        if (!vm) g_last_error = "create_vm returned null";
        return reinterpret_cast<jlong>(vm);
    } catch (const std::exception& e) {
        g_last_error = std::string("createVm: ") + e.what();
        return 0;
    } catch (...) {
        g_last_error = "createVm: unknown native exception";
        return 0;
    }
}

JNIEXPORT void JNICALL
Java_com_xmrforge_miner_RandomXBridge_nativeDestroyVm(JNIEnv*, jobject, jlong handle) {
    try {
        if (handle) randomx_destroy_vm(reinterpret_cast<randomx_vm*>(handle));
    } catch (...) {}
}

// Hashes blob with nonce written at byte offset 39 (Monero block template).
// Returns 32-byte hash, or null on error.
JNIEXPORT jbyteArray JNICALL
Java_com_xmrforge_miner_RandomXBridge_nativeHash(JNIEnv* env, jobject, jlong handle,
                                                 jbyteArray blob, jint nonce) {
    if (!handle) return nullptr;
    try {
        jsize len = env->GetArrayLength(blob);
        if (len < 43) return nullptr;
        std::vector<unsigned char> input(len);
        env->GetByteArrayRegion(blob, 0, len, reinterpret_cast<jbyte*>(input.data()));
        uint32_t n = static_cast<uint32_t>(nonce);
        memcpy(input.data() + 39, &n, 4);
        unsigned char out[32];
        randomx_calculate_hash(reinterpret_cast<randomx_vm*>(handle), input.data(), input.size(), out);
        jbyteArray result = env->NewByteArray(32);
        if (!result) return nullptr;
        env->SetByteArrayRegion(result, 0, 32, reinterpret_cast<jbyte*>(out));
        return result;
    } catch (...) {
        return nullptr;
    }
}

}  // extern "C"
