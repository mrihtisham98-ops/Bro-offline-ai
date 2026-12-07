#include <jni.h>
#include <string>
#include <vector>
#include <atomic>
#include <mutex>
#include <android/log.h>
#include "llama.h"

#define LOG_TAG "BRO-LLAMA"
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

static llama_model * g_model = nullptr;
static llama_context * g_ctx = nullptr;
static llama_sampler * g_sampler = nullptr;
static std::atomic<bool> g_stop(false);
static std::mutex g_mutex;
static std::string g_error;

static void release_model() {
    if (g_sampler) { llama_sampler_free(g_sampler); g_sampler = nullptr; }
    if (g_ctx) { llama_free(g_ctx); g_ctx = nullptr; }
    if (g_model) { llama_model_free(g_model); g_model = nullptr; }
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_ihtisham_broofflineai_MainActivity_nativeInit(
        JNIEnv * env, jobject, jstring modelPath, jint contextSize, jint threads) {
    const char * path = env->GetStringUTFChars(modelPath, nullptr);
    std::lock_guard<std::mutex> lock(g_mutex);
    release_model();
    g_error.clear();
    g_stop.store(false);

    llama_model_params model_params = llama_model_default_params();
    model_params.load_mode = LLAMA_LOAD_MODE_MMAP;
    llama_backend_init();
    g_model = llama_model_load_from_file(path, model_params);
    env->ReleaseStringUTFChars(modelPath, path);

    if (!g_model) {
        g_error = "Could not load GGUF. Check file integrity and available RAM.";
        return JNI_FALSE;
    }

    llama_context_params ctx_params = llama_context_default_params();
    ctx_params.n_ctx = (uint32_t) contextSize;
    ctx_params.n_batch = 512;
    ctx_params.n_threads = threads;
    ctx_params.n_threads_batch = threads;
    g_ctx = llama_init_from_model(g_model, ctx_params);
    if (!g_ctx) {
        g_error = "Could not create inference context. Try a smaller model or lower context size.";
        release_model();
        return JNI_FALSE;
    }

    g_sampler = llama_sampler_chain_init(llama_sampler_chain_default_params());
    llama_sampler_chain_add(g_sampler, llama_sampler_init_top_k(40));
    llama_sampler_chain_add(g_sampler, llama_sampler_init_top_p(0.90f, 1));
    llama_sampler_chain_add(g_sampler, llama_sampler_init_temp(0.70f));
    llama_sampler_chain_add(g_sampler, llama_sampler_init_dist(LLAMA_DEFAULT_SEED));
    return JNI_TRUE;
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_ihtisham_broofflineai_MainActivity_nativeGenerate(
        JNIEnv * env, jobject, jstring jPrompt) {
    const char * promptChars = env->GetStringUTFChars(jPrompt, nullptr);
    std::string prompt(promptChars);
    env->ReleaseStringUTFChars(jPrompt, promptChars);

    std::lock_guard<std::mutex> lock(g_mutex);
    if (!g_model || !g_ctx || !g_sampler) {
        return env->NewStringUTF("No model is loaded.");
    }

    g_stop.store(false);
    const llama_vocab * vocab = llama_model_get_vocab(g_model);
    int maxTokens = 2048;
    std::vector<llama_token> tokens(maxTokens);
    int n_tokens = llama_tokenize(vocab, prompt.c_str(), (int) prompt.size(),
                                  tokens.data(), (int) tokens.size(), true, true);
    if (n_tokens < 0) {
        tokens.resize(-n_tokens);
        n_tokens = llama_tokenize(vocab, prompt.c_str(), (int) prompt.size(),
                                  tokens.data(), (int) tokens.size(), true, true);
    }
    if (n_tokens <= 0 || n_tokens > 1600) {
        return env->NewStringUTF("Prompt is too long or could not be tokenized.");
    }

    llama_memory_clear(llama_get_memory(g_ctx), true);
    llama_batch batch = llama_batch_get_one(tokens.data(), n_tokens);
    if (llama_decode(g_ctx, batch) != 0) {
        return env->NewStringUTF("Prompt evaluation failed. Try a smaller model.");
    }

    std::string output;
    char piece[256];
    const int maxNewTokens = 384;
    for (int i = 0; i < maxNewTokens && !g_stop.load(); ++i) {
        llama_token token = llama_sampler_sample(g_sampler, g_ctx, -1);
        if (llama_vocab_is_eog(vocab, token)) break;

        int n = llama_token_to_piece(vocab, token, piece, sizeof(piece), 0, true);
        if (n > 0) output.append(piece, n);

        batch = llama_batch_get_one(&token, 1);
        if (llama_decode(g_ctx, batch) != 0) break;
    }

    if (output.empty() && g_stop.load()) output = "Generation stopped.";
    return env->NewStringUTF(output.c_str());
}

extern "C" JNIEXPORT void JNICALL
Java_com_ihtisham_broofflineai_MainActivity_nativeStop(JNIEnv *, jobject) {
    g_stop.store(true);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_ihtisham_broofflineai_MainActivity_nativeGetLastError(JNIEnv * env, jobject) {
    std::lock_guard<std::mutex> lock(g_mutex);
    return env->NewStringUTF(g_error.empty() ? "Unknown native error." : g_error.c_str());
}

extern "C" JNIEXPORT void JNICALL
Java_com_ihtisham_broofflineai_MainActivity_nativeRelease(JNIEnv *, jobject) {
    std::lock_guard<std::mutex> lock(g_mutex);
    g_stop.store(true);
    release_model();
}
