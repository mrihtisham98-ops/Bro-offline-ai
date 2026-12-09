#include <jni.h>
#include <string>
#include <vector>
#include <atomic>
#include <mutex>
#include <android/log.h>
#include "llama.h"

#define LOG_TAG "BRO-LLAMA"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

static llama_model * g_model = nullptr;
static llama_context * g_ctx = nullptr;
static llama_sampler * g_sampler = nullptr;
static std::atomic<bool> g_stop(false);
static std::mutex g_mutex;
static std::string g_error;
static std::atomic<bool> g_backend_initialized(false);

// llama.cpp calls this during CPU graph evaluation. This makes STOP interrupt
// an active decode instead of waiting for the current decode to finish.
static bool bro_abort_callback(void *) {
    return g_stop.load(std::memory_order_relaxed);
}

static void release_model() {
    if (g_sampler) { llama_sampler_free(g_sampler); g_sampler = nullptr; }
    if (g_ctx) { llama_free(g_ctx); g_ctx = nullptr; }
    if (g_model) { llama_model_free(g_model); g_model = nullptr; }
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_ihtisham_broofflineai_MainActivity_nativeInit(
        JNIEnv * env, jobject, jstring modelPath, jint contextSize, jint threads) {
    if (modelPath == nullptr) return JNI_FALSE;
    const char * path = env->GetStringUTFChars(modelPath, nullptr);
    if (path == nullptr) return JNI_FALSE;

    std::lock_guard<std::mutex> lock(g_mutex);
    release_model();
    g_error.clear();
    g_stop.store(false);

    if (!g_backend_initialized.exchange(true)) {
        llama_backend_init();
    }

    llama_model_params model_params = llama_model_default_params();
    model_params.load_mode = LLAMA_LOAD_MODE_MMAP;
    g_model = llama_model_load_from_file(path, model_params);
    env->ReleaseStringUTFChars(modelPath, path);

    if (!g_model) {
        g_error = "Could not load GGUF. Check file integrity and available RAM.";
        LOGE("Model load failed");
        return JNI_FALSE;
    }

    llama_context_params ctx_params = llama_context_default_params();
    ctx_params.n_ctx = (uint32_t) (contextSize > 0 ? contextSize : 1024);
    ctx_params.n_batch = 512;
    ctx_params.n_ubatch = 128;
    ctx_params.n_threads = (uint32_t) (threads > 0 ? threads : 2);
    ctx_params.n_threads_batch = ctx_params.n_threads;
    ctx_params.abort_callback = bro_abort_callback;
    ctx_params.abort_callback_data = nullptr;

    g_ctx = llama_init_from_model(g_model, ctx_params);
    if (!g_ctx) {
        g_error = "Could not create inference context. Close other apps and try again.";
        LOGE("Context creation failed");
        release_model();
        return JNI_FALSE;
    }

    g_sampler = llama_sampler_chain_init(llama_sampler_chain_default_params());
    llama_sampler_chain_add(g_sampler, llama_sampler_init_top_k(40));
    llama_sampler_chain_add(g_sampler, llama_sampler_init_top_p(0.90f, 1));
    llama_sampler_chain_add(g_sampler, llama_sampler_init_temp(0.70f));
    llama_sampler_chain_add(g_sampler, llama_sampler_init_dist(LLAMA_DEFAULT_SEED));
    LOGI("Model initialized: context=%u threads=%u", ctx_params.n_ctx, ctx_params.n_threads);
    return JNI_TRUE;
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_ihtisham_broofflineai_MainActivity_nativeGenerate(
        JNIEnv * env, jobject, jstring jPrompt, jobject listener) {
    if (jPrompt == nullptr) return env->NewStringUTF("Message is empty.");
    const char * promptChars = env->GetStringUTFChars(jPrompt, nullptr);
    if (promptChars == nullptr) return env->NewStringUTF("Could not read message.");
    std::string userPrompt(promptChars);
    env->ReleaseStringUTFChars(jPrompt, promptChars);
    jclass listenerClass = listener ? env->GetObjectClass(listener) : nullptr;
    jmethodID progressMethod = listenerClass ? env->GetMethodID(listenerClass, "onProgress", "(Ljava/lang/String;I)V") : nullptr;
    auto reportProgress = [&](const std::string & stage, int percent) {
        if (listener && progressMethod) {
            jstring jStage = env->NewStringUTF(stage.c_str());
            env->CallVoidMethod(listener, progressMethod, jStage, (jint)percent);
            env->DeleteLocalRef(jStage);
            if (env->ExceptionCheck()) env->ExceptionClear();
        }
    };
    reportProgress("Reading your request", 3);

    std::lock_guard<std::mutex> lock(g_mutex);
    if (!g_model || !g_ctx || !g_sampler) {
        return env->NewStringUTF("No model is loaded.");
    }

    g_stop.store(false);
    llama_sampler_reset(g_sampler);
    const llama_vocab * vocab = llama_model_get_vocab(g_model);

    // Qwen2.5-Instruct uses the ChatML message format.
    const std::string prompt =
            "<|im_start|>system\nYou are BRO, a helpful offline AI assistant. "
            "Give clear and concise answers.\n<|im_end|>\n"
            "<|im_start|>user\n" + userPrompt +
            "<|im_end|>\n<|im_start|>assistant\n";

    const int maxPromptTokens = 1150;
    std::vector<llama_token> tokens(maxPromptTokens);
    int n_tokens = llama_tokenize(vocab, prompt.c_str(), (int) prompt.size(),
                                  tokens.data(), (int) tokens.size(), true, true);
    if (n_tokens < 0) {
        return env->NewStringUTF("Message is too long for the phone's local context. Try a shorter message.");
    }
    if (n_tokens <= 0) {
        return env->NewStringUTF("Could not tokenize the message.");
    }
    tokens.resize(n_tokens);

    llama_memory_clear(llama_get_memory(g_ctx), true);
    llama_batch batch = llama_batch_get_one(tokens.data(), n_tokens);
    reportProgress("Preparing model context", 8);
    const int promptResult = llama_decode(g_ctx, batch);
    if (promptResult != 0) {
        LOGE("Prompt decode failed: %d", promptResult);
        if (g_stop.load()) return env->NewStringUTF("Generation stopped.");
        return env->NewStringUTF(promptResult == 1
                ? "Prompt is too large for the model context. Try a shorter message."
                : "Prompt evaluation failed. Check the model file and try again.");
    }

    reportProgress("Writing response", 10);
    std::string output;
    char piece[512];
    // Increased from 160: longer code answers are possible, subject to model/context limits.
    const int maxNewTokens = 768;
    bool reachedTokenLimit = true;
    for (int i = 0; i < maxNewTokens && !g_stop.load(); ++i) {
        llama_token token = llama_sampler_sample(g_sampler, g_ctx, -1);
        if (llama_vocab_is_eog(vocab, token)) { reachedTokenLimit = false; break; }

        int n = llama_token_to_piece(vocab, token, piece, sizeof(piece), 0, true);
        if (n < 0) {
            std::vector<char> largePiece((size_t)(-n));
            n = llama_token_to_piece(vocab, token, largePiece.data(), (int)largePiece.size(), 0, true);
            if (n > 0) output.append(largePiece.data(), n);
        } else if (n > 0) {
            output.append(piece, n);
        }

        if ((i % 8) == 0) {
            int percent = 10 + (int)((i * 86.0f) / maxNewTokens);
            if (percent > 96) percent = 96;
            reportProgress("Writing response · token " + std::to_string(i + 1), percent);
        }
        batch = llama_batch_get_one(&token, 1);
        const int decodeResult = llama_decode(g_ctx, batch);
        if (decodeResult != 0) {
            if (g_stop.load()) break;
            LOGE("Token decode failed at token %d: %d", i, decodeResult);
            if (output.empty()) output = "Local inference decode error: " + std::to_string(decodeResult) + ".";
            break;
        }
    }

    if (reachedTokenLimit && !g_stop.load()) {
        size_t fenceCount = 0, fencePos = 0;
        while ((fencePos = output.find("```", fencePos)) != std::string::npos) { ++fenceCount; fencePos += 3; }
        if ((fenceCount % 2) != 0) output += "\n```";
        output += "\n\n[Response limit reached after 768 tokens. The answer may be incomplete. Ask BRO: CONTINUE.]";
    }
    if (g_stop.load() && output.empty()) output = "Generation stopped.";
    if (output.empty() && !g_stop.load()) output = "The model returned an empty response. Try again.";
    LOGI("Generation finished. chars=%zu stopped=%d", output.size(), (int)g_stop.load());
    reportProgress(g_stop.load() ? "Generation stopped" : "Response ready", 100);
    return env->NewStringUTF(output.c_str());
}

extern "C" JNIEXPORT void JNICALL
Java_com_ihtisham_broofflineai_MainActivity_nativeStop(JNIEnv *, jobject) {
    g_stop.store(true, std::memory_order_relaxed);
    LOGI("Stop requested");
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_ihtisham_broofflineai_MainActivity_nativeGetLastError(JNIEnv * env, jobject) {
    std::lock_guard<std::mutex> lock(g_mutex);
    return env->NewStringUTF(g_error.empty() ? "Unknown native error." : g_error.c_str());
}

extern "C" JNIEXPORT void JNICALL
Java_com_ihtisham_broofflineai_MainActivity_nativeRelease(JNIEnv *, jobject) {
    g_stop.store(true);
    std::lock_guard<std::mutex> lock(g_mutex);
    release_model();
    LOGI("Model released");
}
