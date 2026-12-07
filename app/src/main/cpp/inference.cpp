#include <jni.h>
#include <algorithm>
#include <atomic>
#include <memory>
#include <stdexcept>
#include <string>
#include <vector>
#include "llama.h"
#include "chat.h"

namespace {
struct Session {
    std::atomic_bool cancelled{false};
    std::unique_ptr<llama_model, decltype(&llama_model_free)> model{nullptr, llama_model_free};
    common_chat_templates_ptr templates;
    std::unique_ptr<llama_context, decltype(&llama_free)> context{nullptr, llama_free};
    std::unique_ptr<llama_sampler, decltype(&llama_sampler_free)> sampler{nullptr, llama_sampler_free};
    int context_capacity = 0;
    llama_token pending_token = LLAMA_TOKEN_NULL;
    int remaining = 0;
    int output_limit = 0;
};
Session & session(jlong id) { return *reinterpret_cast<Session *>(id); }
void fail(JNIEnv * env, const char * message) {
    if (env->ExceptionCheck()) return;
    jclass type = env->FindClass("java/io/IOException");
    if (type) env->ThrowNew(type, message);
}
std::string bytes(JNIEnv * env, jbyteArray array) {
    std::string value(env->GetArrayLength(array), '\0');
    env->GetByteArrayRegion(array, 0, value.size(), reinterpret_cast<jbyte *>(value.data()));
    return value;
}
jbyteArray output(JNIEnv * env, const std::string & value) {
    auto array = env->NewByteArray(value.size());
    if (array && !value.empty()) env->SetByteArrayRegion(array, 0, value.size(), reinterpret_cast<const jbyte *>(value.data()));
    return array;
}
bool abort_decode(void * state) { return static_cast<Session *>(state)->cancelled.load(); }
bool continue_load(float, void * state) { return !abort_decode(state); }
std::vector<llama_token> prompt_tokens(Session & s, common_chat_templates_inputs & input) {
    const auto prompt = common_chat_templates_apply(s.templates.get(), input).prompt;
    const auto * vocab = llama_model_get_vocab(s.model.get());
    std::vector<llama_token> tokens;
    bool first = true;
    for (const auto & part : prompt.parts) {
        if (part.text.empty()) continue;
        const bool parse_special = !part.is_input;
        int count = llama_tokenize(vocab, part.text.data(), part.text.size(), nullptr, 0, first, parse_special);
        if (count < 0) {
            const auto offset = tokens.size();
            tokens.resize(offset - count);
            if (llama_tokenize(vocab, part.text.data(), part.text.size(), tokens.data() + offset, -count, first, parse_special) != -count)
                throw std::runtime_error("Tokenization failed");
        }
        first = false;
    }
    if (tokens.empty()) throw std::runtime_error("Empty model prompt");
    return tokens;
}
}

#define JNI_METHOD(name) Java_com_allniteco_nitelm_core_NativeBridge_##name

extern "C" JNIEXPORT jlong JNICALL JNI_METHOD(create)(JNIEnv * env, jobject) {
    try {
        static const bool initialized = [] { llama_log_set([](ggml_log_level, const char *, void *) {}, nullptr); llama_backend_init(); return true; }();
        (void) initialized;
        return reinterpret_cast<jlong>(new Session());
    } catch (...) { fail(env, "Could not initialize the CPU runtime"); return 0; }
}
extern "C" JNIEXPORT void JNICALL JNI_METHOD(destroy)(JNIEnv *, jobject, jlong id) {
    delete reinterpret_cast<Session *>(id);
}
extern "C" JNIEXPORT void JNICALL JNI_METHOD(cancel)(JNIEnv *, jobject, jlong id) { session(id).cancelled = true; }
extern "C" JNIEXPORT void JNICALL JNI_METHOD(resetCancellation)(JNIEnv *, jobject, jlong id) { session(id).cancelled = false; }

extern "C" JNIEXPORT jboolean JNICALL JNI_METHOD(load)(JNIEnv * env, jobject, jlong id, jbyteArray path) {
    auto & s = session(id);
    try {
        auto params = llama_model_default_params();
        params.n_gpu_layers = 0;
        params.load_mode = LLAMA_LOAD_MODE_MMAP;
        params.check_tensors = true;
        params.progress_callback = continue_load;
        params.progress_callback_user_data = &s;
        s.model.reset(llama_model_load_from_file(bytes(env, path).c_str(), params));
        if (s.cancelled) return false;
        if (!s.model || !llama_model_chat_template(s.model.get(), nullptr)) {
            fail(env, "The model could not be loaded with a supported chat template");
            return false;
        }
        s.templates = common_chat_templates_init(s.model.get(), "");
        return true;
    } catch (...) { fail(env, "The runtime could not load this model"); return false; }
}
extern "C" JNIEXPORT void JNICALL JNI_METHOD(end)(JNIEnv *, jobject, jlong id, jboolean keep_context) {
    auto & s = session(id);
    s.sampler.reset();
    s.pending_token = LLAMA_TOKEN_NULL;
    if (!keep_context) {
        s.context.reset();
        s.context_capacity = 0;
    }
}

extern "C" JNIEXPORT void JNICALL JNI_METHOD(setThreads)(JNIEnv *, jobject, jlong id, jint threads) {
    auto & s = session(id);
    if (s.context) llama_set_n_threads(s.context.get(), threads, threads);
}

extern "C" JNIEXPORT jint JNICALL JNI_METHOD(prepare)(JNIEnv * env, jobject, jlong id, jobjectArray messages,
    jint context, jint limit, jint threads, jfloat temperature, jfloat topP, jfloat presencePenalty, jint topK, jint seed, jboolean continuing, jboolean thinking) {
    auto & s = session(id);
    try {
        common_chat_templates_inputs input;
        input.use_jinja = true;
        input.enable_thinking = thinking && !continuing;
        input.add_generation_prompt = !continuing;
        if (continuing) input.continue_final_message = COMMON_CHAT_CONTINUATION_CONTENT;
        const int count = env->GetArrayLength(messages);
        for (int i = 0; i < count; ++i) {
            auto array = static_cast<jbyteArray>(env->GetObjectArrayElement(messages, i));
            auto value = bytes(env, array);
            env->DeleteLocalRef(array);
            input.messages.emplace_back();
            input.messages.back().role = value.at(0) == 'u' ? "user" : "assistant";
            input.messages.back().content = value.substr(1);
        }

        auto tokens = prompt_tokens(s, input);
        while (tokens.size() + limit > static_cast<size_t>(context) && !s.cancelled) {
            const auto next = std::find_if(input.messages.begin() + 1, input.messages.end(),
                [](const auto & message) { return message.role == "user"; });
            if (next == input.messages.end()) break;
            input.messages.erase(input.messages.begin(), next);
            tokens = prompt_tokens(s, input);
        }
        if (s.cancelled) return 0;
        if (tokens.size() >= static_cast<size_t>(context)) {
            fail(env, "The latest prompt exceeds the context budget. Shorten it or reduce the output limit.");
            return 0;
        }
        if (s.context && s.context_capacity == context) {
            auto memory = llama_get_memory(s.context.get());
            if (memory) llama_memory_clear(memory, true);
            llama_set_n_threads(s.context.get(), threads, threads);
        } else {
            s.context.reset();
            auto params = llama_context_default_params();
            params.n_ctx = context;
            params.n_batch = 128;
            params.n_ubatch = 128;
            params.n_threads = threads;
            params.n_threads_batch = threads;
            params.abort_callback = abort_decode;
            params.abort_callback_data = &s;
            s.context.reset(llama_init_from_model(s.model.get(), params));
            s.context_capacity = context;
        }
        if (!s.context) { fail(env, "Insufficient resources to initialize the model context"); return 0; }
        auto sampling = llama_sampler_chain_default_params();
        s.sampler.reset(llama_sampler_chain_init(sampling));
        if (!s.sampler) { fail(env, "Could not initialize sampling"); return 0; }
        if (temperature == 0) {
            llama_sampler_chain_add(s.sampler.get(), llama_sampler_init_greedy());
        } else {
            const auto n_vocab = llama_vocab_n_tokens(llama_model_get_vocab(s.model.get()));
            if (presencePenalty > 0) {
                llama_sampler_chain_add(s.sampler.get(), llama_sampler_init_penalties(n_vocab, limit, 1.0f, 0.0f, presencePenalty));
            }
            llama_sampler_chain_add(s.sampler.get(), llama_sampler_init_top_k(topK));
            llama_sampler_chain_add(s.sampler.get(), llama_sampler_init_top_p(topP, 1));
            llama_sampler_chain_add(s.sampler.get(), llama_sampler_init_temp(temperature));
            llama_sampler_chain_add(s.sampler.get(), llama_sampler_init_dist(static_cast<uint32_t>(seed)));
        }
        s.output_limit = std::min<int>(limit, context - static_cast<int>(tokens.size()));
        s.remaining = s.output_limit;
        s.pending_token = LLAMA_TOKEN_NULL;
        const int total = tokens.size();
        for (int offset = 0; offset < total; offset += 128) {
            if (s.cancelled) return 0;
            const auto batch = llama_batch_get_one(tokens.data() + offset, std::min(128, total - offset));
            if (llama_decode(s.context.get(), batch) != 0) {
                if (!s.cancelled) fail(env, "Model prompt evaluation failed");
                return 0;
            }
        }
        return total;
    } catch (...) { fail(env, "Could not format or evaluate the model prompt"); return 0; }
}
extern "C" JNIEXPORT jint JNICALL JNI_METHOD(outputLimit)(JNIEnv *, jobject, jlong id) {
    return session(id).output_limit;
}
extern "C" JNIEXPORT jbyteArray JNICALL JNI_METHOD(next)(JNIEnv * env, jobject, jlong id) {
    auto & s = session(id);
    try {
        if (s.cancelled || s.remaining <= 0) return nullptr;
        if (s.pending_token != LLAMA_TOKEN_NULL &&
            llama_decode(s.context.get(), llama_batch_get_one(&s.pending_token, 1)) != 0) {
            if (!s.cancelled) fail(env, "Model token evaluation failed");
            return nullptr;
        }
        if (s.cancelled) return nullptr;
        auto token = llama_sampler_sample(s.sampler.get(), s.context.get(), -1);
        const auto * vocab = llama_model_get_vocab(s.model.get());
        if (llama_vocab_is_eog(vocab, token)) return nullptr;
        std::string piece(64, '\0');
        int size = llama_token_to_piece(vocab, token, piece.data(), piece.size(), 0, false);
        if (size < 0) {
            piece.resize(-size);
            size = llama_token_to_piece(vocab, token, piece.data(), piece.size(), 0, false);
        }
        if (size < 0) { fail(env, "Could not decode a generated token"); return nullptr; }
        piece.resize(size);
        --s.remaining;
        s.pending_token = token;
        return output(env, piece);
    } catch (...) { fail(env, "Token generation failed"); return nullptr; }
}
