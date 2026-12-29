// JNI bridge: RandomX light-mode hashing for XMR Forge (education miner).
// One shared cache (256 MB) per seed; one VM per mining thread.
#include <jni.h>
#include <cstring>
#include <mutex>
#include <vector>
#include "randomx.h"

static randomx_cache* g_cache = nullptr;
static std::vector<unsigned char> g_seed;
static std::mutex g_mutex;

extern "C" {

JNIEXPORT jboolean JNICALL
Java_com_xmrforge_miner_RandomXBridge_nativeInitCache(JNIEnv* env, jobject, jbyteArray seed) {
    std::lock_guard<std::mutex> lock(g_mutex);
    jsize len = env->GetArrayLength(seed);
    std::vector<unsigned char> seedBytes(len);
    env->GetByteArrayRegion(seed, 0, len, reinterpret_cast<jbyte*>(seedBytes.data()));
    if (g_cache && seedBytes == g_seed) return JNI_TRUE;
    if (!g_cache) {
        randomx_flags flags = randomx_get_flags();
        // Light mode: no FULL_MEM (2 GB dataset would kill low-end phones).
        flags = static_cast<randomx_flags>(flags & ~RANDOMX_FLAG_FULL_MEM);
        g_cache = randomx_alloc_cache(flags);
        if (!g_cache) return JNI_FALSE;
    }
    randomx_init_cache(g_cache, seedBytes.data(), seedBytes.size());
    g_seed = seedBytes;
    return JNI_TRUE;
}

JNIEXPORT jlong JNICALL
Java_com_xmrforge_miner_RandomXBridge_nativeCreateVm(JNIEnv*, jobject) {
    std::lock_guard<std::mutex> lock(g_mutex);
    if (!g_cache) return 0;
    randomx_flags flags = randomx_get_flags();
    flags = static_cast<randomx_flags>(flags & ~RANDOMX_FLAG_FULL_MEM);
    randomx_vm* vm = randomx_create_vm(flags, g_cache, nullptr);
    return reinterpret_cast<jlong>(vm);
}

JNIEXPORT void JNICALL
Java_com_xmrforge_miner_RandomXBridge_nativeDestroyVm(JNIEnv*, jobject, jlong handle) {
    if (handle) randomx_destroy_vm(reinterpret_cast<randomx_vm*>(handle));
}

// Hashes blob with nonce written at byte offset 39 (Monero block template).
// Returns 32-byte hash, or null on error.
JNIEXPORT jbyteArray JNICALL
Java_com_xmrforge_miner_RandomXBridge_nativeHash(JNIEnv* env, jobject, jlong handle,
                                                 jbyteArray blob, jint nonce) {
    if (!handle) return nullptr;
    jsize len = env->GetArrayLength(blob);
    if (len < 43) return nullptr;
    std::vector<unsigned char> input(len);
    env->GetByteArrayRegion(blob, 0, len, reinterpret_cast<jbyte*>(input.data()));
    uint32_t n = static_cast<uint32_t>(nonce);
    memcpy(input.data() + 39, &n, 4);
    unsigned char out[32];
    randomx_calculate_hash(reinterpret_cast<randomx_vm*>(handle), input.data(), input.size(), out);
    jbyteArray result = env->NewByteArray(32);
    env->SetByteArrayRegion(result, 0, 32, reinterpret_cast<jbyte*>(out));
    return result;
}

}  // extern "C"
