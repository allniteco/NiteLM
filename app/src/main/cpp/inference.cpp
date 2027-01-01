#include <jni.h>
#include <algorithm>
#include <atomic>
#include <cmath>
#include <deque>
#include <memory>
#include <stdexcept>
#include <string>
#include <vector>
#include "llama.h"
#include "chat.h"
#include "mtmd.h"
#include "mtmd-helper.h"
#include "ggml-backend.h"
#include "ggml-cpu.h"
#include <android/log.h>
#include <dlfcn.h>

namespace {
/** A function of the CPU build that was loaded: on phones it is a library of its own, not linked here. */
template <typename F> F * cpu_function(const char * name) {
    auto * device = ggml_backend_dev_by_type(GGML_BACKEND_DEVICE_TYPE_CPU);
    return device ? reinterpret_cast<F *>(ggml_backend_reg_get_proc_address(ggml_backend_dev_backend_reg(device), name)) : nullptr;
}
void free_pool(ggml_threadpool * pool) {
    if (const auto release = pool ? cpu_function<decltype(ggml_threadpool_free)>("ggml_threadpool_free") : nullptr) release(pool);
}
struct Session {
    std::atomic_bool cancelled{false};
    std::unique_ptr<llama_model, decltype(&llama_model_free)> model{nullptr, llama_model_free};
    common_chat_templates_ptr templates;
    /**
     * Worker threads kept for as long as the context: without them ggml starts and ends its threads for every single token.
     * The last one works; those before it, of another size, sleep, as the context still points to them when it changes over.
     */
    std::vector<std::unique_ptr<ggml_threadpool, decltype(&free_pool)>> pools;
    int pool_threads = 0;
    std::unique_ptr<llama_context, decltype(&llama_free)> context{nullptr, llama_free};
    std::unique_ptr<llama_sampler, decltype(&llama_sampler_free)> sampler{nullptr, llama_sampler_free};
    int context_capacity = 0;
    /** The tokens in the context's memory, in order: a new prompt that starts the same way is only read from where it differs. */
    std::vector<llama_token> past;
    /**
     * Recurrent state saved after the first [checkpoint_tokens] of [past]. Hybrid models (Qwen3.5) cannot rewind their
     * recurrent layers, so a new turn resumes from here: the end of the history before the latest request.
     */
    std::vector<uint8_t> checkpoint;
    size_t checkpoint_tokens = 0;
    /** Where the checkpoint stands in the model's own count, in which a picture takes fewer places than it has tokens. */
    llama_pos checkpoint_pos = 0;
    /** The same after a prompt that asks for reasoning, up to where it says so: asking again without reasoning goes on from here. */
    std::vector<uint8_t> asked;
    size_t asked_tokens = 0;
    llama_token pending_token = LLAMA_TOKEN_NULL;
    int remaining = 0;
    int output_limit = 0;
    /** What is still to be read before the next question comes (see readAhead); [past] says how far it got. */
    std::vector<llama_token> ahead;
    /** Tests only: each generated token with its top logit and its lead over the runner-up, since the last prompt. */
    bool trace = false;
    std::vector<float> traced;
    /** Tests only: extra positions where prompt reading starts a new batch, to reproduce another run's batches. */
    std::vector<size_t> splits;
};
Session & session(jlong id) { return *reinterpret_cast<Session *>(id); }
void forget(Session & s) {
    s.past.clear();
    s.checkpoint.clear();
    s.checkpoint_tokens = 0;
    s.asked.clear();
    s.asked_tokens = 0;
}
void use_threads(Session & s, int threads) {
    llama_set_n_threads(s.context.get(), threads, threads);
    if (s.pool_threads == threads) return;
    const auto start = cpu_function<decltype(ggml_threadpool_new)>("ggml_threadpool_new");
    auto params = ggml_threadpool_params_default(threads);
    auto * pool = start ? start(&params) : nullptr;
    if (!pool) return;
    s.pools.emplace_back(pool, free_pool);
    s.pool_threads = threads;
    llama_attach_threadpool(s.context.get(), pool, nullptr);
}
void drop_context(Session & s) {
    s.context.reset();
    s.pools.clear();
    s.pool_threads = 0;
    s.context_capacity = 0;
}
/** The recurrent state as it is now, to go back to later; empty when it cannot be saved. */
std::vector<uint8_t> save_state(Session & s) {
    std::vector<uint8_t> state(llama_state_seq_get_size_ext(s.context.get(), 0, LLAMA_STATE_SEQ_FLAGS_PARTIAL_ONLY));
    if (llama_state_seq_get_data_ext(s.context.get(), state.data(), state.size(), 0, LLAMA_STATE_SEQ_FLAGS_PARTIAL_ONLY) != state.size()) state.clear();
    return state;
}
size_t shared_prefix(const std::vector<llama_token> & a, const std::vector<llama_token> & b) {
    size_t n = 0;
    while (n < a.size() && n < b.size() && a[n] == b[n]) ++n;
    return n;
}
/** How many of [tokens] are already in memory: the memory is cut back to them, or cleared when that is impossible. */
size_t reuse_memory(Session & s, const std::vector<llama_token> & tokens) {
    auto memory = llama_get_memory(s.context.get());
    // At least the last token is read again: its logits start the answer.
    const size_t shared = std::min(shared_prefix(s.past, tokens), tokens.size() - 1);
    if (shared > 0 && llama_memory_seq_rm(memory, 0, shared, -1)) return shared;
    const auto back = [&](const std::vector<uint8_t> & state, size_t at) {
        return at > 0 && at <= shared &&
            llama_state_seq_set_data_ext(s.context.get(), state.data(), state.size(), 0, LLAMA_STATE_SEQ_FLAGS_PARTIAL_ONLY) &&
            llama_memory_seq_rm(memory, 0, at, -1);
    };
    if (back(s.asked, s.asked_tokens)) return s.asked_tokens;
    if (back(s.checkpoint, s.checkpoint_tokens)) return s.checkpoint_tokens;
    llama_memory_clear(memory, true);
    forget(s);
    return 0;
}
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
/**
 * Loads the fastest build of the CPU maths this phone can run. The builds are packed in the APK (not unpacked to a
 * folder ggml could scan), so each is opened by name and asked for its score: 0 means the CPU lacks its instructions.
 */
bool load_cpu_backend() {
#ifdef GGML_BACKEND_DL
    // The arm64 Android variants of the pinned llama.cpp (ggml/src/CMakeLists.txt): update with the pin.
    // Its armv9 builds are left out: with SVE its attention falls back to plain loops (ggml-cpu/simd-gemm.h), which reading pictures needs most.
    static const char * const variants[] = {"android_armv8.6_1", "android_armv8.2_2", "android_armv8.2_1", "android_armv8.0_1"};
    std::string best;
    int best_score = 0;
    for (const auto * variant : variants) {
        const auto name = std::string("libggml-cpu-") + variant + ".so";
        void * handle = dlopen(name.c_str(), RTLD_NOW | RTLD_LOCAL);
        if (!handle) continue;
        const auto score = reinterpret_cast<int (*)()>(dlsym(handle, "ggml_backend_score"));
        const int value = score ? score() : 0;
        if (value > best_score) { best_score = value; best = name; }
        dlclose(handle);
    }
    if (best.empty() || !ggml_backend_load(best.c_str())) return false;
    __android_log_print(ANDROID_LOG_INFO, "NiteNative", "CPU maths: %s", best.c_str());
#endif
    return true;
}
bool abort_decode(void * state) { return static_cast<Session *>(state)->cancelled.load(); }
bool continue_load(float, void * state) { return !abort_decode(state); }
// Some templates (Gemma, Mistral) refuse two messages in a row from one speaker, or a system message. Only for those,
// neighbours are joined and then the system message is moved into the first request.
common_chat_params render(Session & s, const common_chat_templates_inputs & input) {
    try { return common_chat_templates_apply(s.templates.get(), input); } catch (const std::exception &) {}
    auto joined = input;
    joined.messages.clear();
    for (const auto & message : input.messages) {
        if (!joined.messages.empty() && joined.messages.back().role == message.role) joined.messages.back().content += "\n\n" + message.content;
        else joined.messages.push_back(message);
    }
    try { return common_chat_templates_apply(s.templates.get(), joined); } catch (const std::exception &) {}
    if (joined.messages.size() < 2 || joined.messages[0].role != "system" || joined.messages[1].role != "user")
        throw std::runtime_error("The chat template cannot be used");
    joined.messages[1].content = joined.messages[0].content + "\n\n" + joined.messages[1].content;
    joined.messages.erase(joined.messages.begin());
    return common_chat_templates_apply(s.templates.get(), joined);
}
std::vector<llama_token> prompt_tokens(Session & s, common_chat_templates_inputs & input) {
    const auto prompt = render(s, input).prompt;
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
/** The model's picture part. It is held only while a prompt is read: it takes 200 to 700 MB the answer does not need. */
using Eyes = std::unique_ptr<mtmd_context, decltype(&mtmd_free)>;
using Chunks = std::unique_ptr<mtmd_input_chunks, decltype(&mtmd_input_chunks_free)>;
using Picture = std::unique_ptr<mtmd_bitmap, decltype(&mtmd_bitmap_free)>;
/** Where the pictures go in the message they were sent with; taken out of anything a person wrote. */
const std::string PICTURES = "<__pictures__>";
/** The prompt as tokens with [pictures] in it. What people wrote is never read as control tokens, as in prompt_tokens. */
Chunks picture_prompt(Session & s, mtmd_context * eyes, common_chat_templates_inputs & input, const std::vector<Picture> & pictures) {
    const auto prompt = render(s, input).prompt;
    std::vector<mtmd_input_part> parts;
    // Deques: the parts point into them.
    std::deque<std::string> words;
    std::deque<mtmd_input_text> texts;
    const auto text = [&](std::string value, bool special) {
        if (value.empty()) return;
        words.push_back(std::move(value));
        texts.push_back({});
        texts.back().text = words.back().c_str();
        texts.back().text_len = words.back().size();
        texts.back().parse_special = special;
        parts.push_back({&texts.back(), nullptr});
    };
    for (const auto & part : prompt.parts) {
        const auto at = part.text.find(PICTURES);
        text(part.text.substr(0, at), !part.is_input);
        if (at == std::string::npos) continue;
        for (const auto & picture : pictures) parts.push_back({nullptr, picture.get()});
        text(part.text.substr(at + PICTURES.size()), !part.is_input);
    }
    std::vector<const mtmd_input_part *> list;
    for (const auto & part : parts) list.push_back(&part);
    Chunks chunks(mtmd_input_chunks_init(), mtmd_input_chunks_free);
    if (mtmd_tokenize_from_parts(eyes, chunks.get(), list.data(), list.size(), true) != 0)
        throw std::runtime_error("The picture could not be prepared");
    return chunks;
}
/** Loads the picture part in [file]; null when it does not go with the model. [most]: the tokens it may make of one picture. */
Eyes open_eyes(Session & s, const std::string & file, int threads, int most) {
    auto params = mtmd_context_params_default();
    params.use_gpu = false;
    params.warmup = false;
    params.print_timings = false;
    params.n_threads = threads;
    params.image_max_tokens = most;
    params.progress_callback = continue_load;
    params.progress_callback_user_data = &s;
    Eyes eyes(mtmd_init_from_file(file.c_str(), s.model.get(), params), mtmd_free);
    if (eyes && !mtmd_support_vision(eyes.get())) eyes.reset();
    return eyes;
}
/** [chunks] as the tokens [Session::past] holds. A picture stands there as a number below zero made from its contents. */
std::vector<llama_token> as_tokens(const mtmd_input_chunks * chunks, size_t count) {
    std::vector<llama_token> all;
    for (size_t i = 0; i < count; ++i) {
        const auto * chunk = mtmd_input_chunks_get(chunks, i);
        size_t n = 0;
        if (const auto * text = mtmd_input_chunk_get_tokens_text(chunk, &n)) all.insert(all.end(), text, text + n);
        else all.insert(all.end(), mtmd_input_chunk_get_n_tokens(chunk),
            -2 - static_cast<llama_token>(std::hash<std::string>{}(mtmd_input_chunk_get_id(chunk)) & 0x3fffffff));
    }
    return all;
}
/** Reads the prompt with its pictures. The state after the last picture is kept, so the questions that follow start there. */
bool look(JNIEnv * env, Session & s, mtmd_context * eyes, const mtmd_input_chunks * chunks) {
    auto * context = s.context.get();
    auto * memory = llama_get_memory(context);
    const size_t count = mtmd_input_chunks_size(chunks);
    size_t start = 0;
    for (size_t i = 0; i < count; ++i)
        if (mtmd_input_chunk_get_type(mtmd_input_chunks_get(chunks, i)) == MTMD_INPUT_CHUNK_TYPE_IMAGE) start = i + 1;
    const size_t after_pictures = start;
    const auto head = as_tokens(chunks, after_pictures);
    llama_pos past = 0;
    std::vector<uint8_t> saved;
    if (s.checkpoint_tokens == head.size() && shared_prefix(s.past, head) == head.size() &&
        llama_state_seq_set_data_ext(context, s.checkpoint.data(), s.checkpoint.size(), 0, LLAMA_STATE_SEQ_FLAGS_PARTIAL_ONLY) &&
        llama_memory_seq_rm(memory, 0, s.checkpoint_pos, -1)) {
        past = s.checkpoint_pos;
        saved = std::move(s.checkpoint);
    } else {
        llama_memory_clear(memory, true);
        start = 0;
    }
    const size_t kept = start ? head.size() : 0;
    forget(s);
    for (size_t i = start; i < count; ++i) {
        // A picture itself is looked at in one go: a stop takes effect right after it.
        if (s.cancelled) return false;
        if (mtmd_helper_eval_chunk_single(eyes, context, mtmd_input_chunks_get(chunks, i), past, 0, 128, i + 1 == count, &past) != 0) {
            if (!s.cancelled) fail(env, "The picture could not be read");
            return false;
        }
        if (i + 1 != after_pictures) continue;
        saved = save_state(s);
        s.checkpoint_pos = past;
    }
    s.past = as_tokens(chunks, count);
    s.checkpoint = std::move(saved);
    s.checkpoint_tokens = s.checkpoint.empty() ? 0 : head.size();
    __android_log_print(ANDROID_LOG_INFO, "NiteNative", "prompt with pictures %zu tokens, %zu reused", s.past.size(), kept);
    return true;
}
}

#define JNI_METHOD(name) Java_com_allniteco_nitelm_core_NativeBridge_##name

extern "C" JNIEXPORT jlong JNICALL JNI_METHOD(create)(JNIEnv * env, jobject) {
    try {
        static const bool initialized = [] {
            llama_log_set([](ggml_log_level, const char *, void *) {}, nullptr);
            mtmd_helper_log_set([](ggml_log_level, const char *, void *) {}, nullptr);
            llama_backend_init();
            return load_cpu_backend();
        }();
        if (!initialized) { fail(env, "Could not initialize the CPU runtime"); return 0; }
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
    s.ahead.clear();
    // Until the next graph wakes them, the kept threads sleep instead of watching for work.
    if (const auto pause = s.pools.empty() ? nullptr : cpu_function<decltype(ggml_threadpool_pause)>("ggml_threadpool_pause")) pause(s.pools.back().get());
    if (!keep_context) {
        drop_context(s);
        forget(s);
    }
}

extern "C" JNIEXPORT void JNICALL JNI_METHOD(setThreads)(JNIEnv *, jobject, jlong id, jint threads) {
    auto & s = session(id);
    if (s.context) use_threads(s, threads);
}

extern "C" JNIEXPORT jint JNICALL JNI_METHOD(prepare)(JNIEnv * env, jobject, jlong id, jobjectArray messages,
    jint context, jint limit, jint threads, jfloat temperature, jfloat topP, jfloat presencePenalty, jint topK, jint seed, jboolean continuing, jboolean thinking,
    jbyteArray eyesFile, jobjectArray pictureFiles, jint pictureTokens, jboolean ahead) {
    auto & s = session(id);
    s.ahead.clear();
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
            // 'p': the message the pictures were sent with.
            const bool shows = value.at(0) == 'p';
            input.messages.back().role = shows || value.at(0) == 'u' ? "user" : value.at(0) == 's' ? "system" : "assistant";
            value.erase(0, 1);
            for (size_t at; (at = value.find(PICTURES)) != std::string::npos;) value.erase(at, PICTURES.size());
            input.messages.back().content = shows ? PICTURES + "\n" + value : value;
        }

        Eyes eyes(nullptr, mtmd_free);
        std::vector<Picture> pictures;
        Chunks chunks(nullptr, mtmd_input_chunks_free);
        if (pictureFiles) {
            eyes = open_eyes(s, bytes(env, eyesFile), threads, pictureTokens);
            if (!eyes) {
                if (!s.cancelled) fail(env, "This model's picture part could not be loaded. Remove it and download it again.");
                return 0;
            }
            for (int i = 0; i < env->GetArrayLength(pictureFiles); ++i) {
                auto array = static_cast<jbyteArray>(env->GetObjectArrayElement(pictureFiles, i));
                const auto file = bytes(env, array);
                env->DeleteLocalRef(array);
                pictures.emplace_back(mtmd_helper_bitmap_init_from_file(eyes.get(), file.c_str(), false, mtmd_helper_init_opt_default()).bitmap, mtmd_bitmap_free);
                if (!pictures.back()) { fail(env, "The picture could not be opened"); return 0; }
            }
        }
        // Reads the messages again after each change; how many tokens they take.
        std::vector<llama_token> tokens;
        const auto measure = [&]() -> size_t {
            if (pictures.empty()) { tokens = prompt_tokens(s, input); return tokens.size(); }
            chunks = picture_prompt(s, eyes.get(), input, pictures);
            return mtmd_helper_get_n_tokens(chunks.get());
        };
        const auto shows = [](const auto & message) { return message.content.find(PICTURES) != std::string::npos; };
        size_t length = measure();
        // Too long: the oldest exchanges go first; the system message stays.
        const auto fixed = input.messages.empty() || input.messages.front().role != "system" ? 0 : 1;
        const auto asks = [](const auto & message) { return message.role == "user"; };
        // Once some have to go, a quarter of the room is freed: the next turns then add to what was read, where dropping just
        // enough would move the beginning, and so read everything again, at every turn. That beginning is kept while it fits.
        // An answer being carried on takes what room is left before it gives up the beginning.
        const size_t room = std::max(context - (continuing ? std::max(limit / 4, 32) : limit), 0);
        bool dropped = false;
        const auto settled = [&] {
            return !dropped || length <= room * 3 / 4 ||
                (s.checkpoint_tokens * 2 >= length && shared_prefix(s.past, tokens) >= s.checkpoint_tokens);
        };
        while ((length > room || !settled()) && !s.cancelled) {
            auto oldest = input.messages.begin() + fixed;
            // The message with the pictures stays too.
            if (oldest != input.messages.end() && shows(*oldest)) oldest = std::find_if(oldest + 1, input.messages.end(), asks);
            if (oldest == input.messages.end()) break;
            const auto next = std::find_if(oldest + 1, input.messages.end(), asks);
            if (next == input.messages.end()) break;
            // The exchange just before the question stays if it fits: the question may be about it.
            if (length <= room && std::find_if(next + 1, input.messages.end(), asks) == input.messages.end()) break;
            input.messages.erase(oldest, next);
            dropped = true;
            length = measure();
        }
        // The checkpoint goes where the latest request's text begins: the next turn starts the same way up to there
        // (the request itself changes, as only the latest one carries the person's response preferences). Found by
        // rendering the prompt with that text swapped for another and seeing where the two part.
        size_t history = 0;
        const auto latest = std::find_if(input.messages.rbegin(), input.messages.rend(),
            [](const auto & message) { return message.role == "user"; });
        if (pictures.empty() && latest != input.messages.rend() && latest + 1 != input.messages.rend()) {
            auto probe = input;
            probe.messages[std::distance(input.messages.begin(), latest.base()) - 1].content = "";
            // Only an optimisation: a template that cannot render the probe simply gets no checkpoint.
            try { history = shared_prefix(prompt_tokens(s, probe), tokens); } catch (...) { history = 0; }
        }
        size_t asked = 0;
        if (pictures.empty() && input.enable_thinking) {
            auto probe = input;
            probe.enable_thinking = false;
            try { asked = shared_prefix(prompt_tokens(s, probe), tokens); } catch (...) { asked = 0; }
        }
        if (s.cancelled) return 0;
        if (length >= static_cast<size_t>(context)) {
            fail(env, "The latest prompt exceeds the context budget. Shorten it or reduce the output limit.");
            return 0;
        }
        if (ahead) {
            if (history == 0) return 0;
            tokens.resize(history);
            if (s.context && s.context_capacity == context && s.checkpoint_tokens == history && shared_prefix(s.past, tokens) == history) return 0;
        }
        size_t reused = 0;
        if (s.context && s.context_capacity == context) {
            if (pictures.empty()) reused = reuse_memory(s, tokens);
        } else {
            drop_context(s);
            forget(s);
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
        use_threads(s, threads);
        if (ahead) {
            if (s.checkpoint_tokens > reused) { s.checkpoint.clear(); s.checkpoint_tokens = 0; }
            s.past.assign(tokens.begin(), tokens.begin() + reused);
            s.ahead = std::move(tokens);
            return static_cast<jint>(s.ahead.size() - reused);
        }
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
        s.output_limit = std::min<int>(limit, context - static_cast<int>(length));
        s.traced.clear();
        s.remaining = s.output_limit;
        s.pending_token = LLAMA_TOKEN_NULL;
        const int total = length;
        // Until the prompt is fully read the memory matches nothing reusable.
        if (!pictures.empty()) return look(env, s, eyes.get(), chunks.get()) ? total : 0;
        const auto checkpoint = std::move(s.checkpoint);
        const auto checkpoint_tokens = s.checkpoint_tokens;
        forget(s);
        auto read = [&](size_t from, size_t to) {
            for (size_t offset = from, end; offset < to; offset = end) {
                if (s.cancelled) return false;
                end = std::min<size_t>(offset + 128, to);
                for (const auto split : s.splits) if (split > offset && split < end) end = split;
                const auto batch = llama_batch_get_one(tokens.data() + offset, end - offset);
                if (llama_decode(s.context.get(), batch) != 0) {
                    if (!s.cancelled) fail(env, "Model prompt evaluation failed");
                    return false;
                }
            }
            return true;
        };
        const size_t kept = reused;
        std::vector<uint8_t> saved;
        size_t saved_tokens = 0;
        if (history > reused) {
            if (!read(reused, history)) return 0;
            saved = save_state(s);
            saved_tokens = saved.empty() ? 0 : history;
            reused = history;
        } else if (checkpoint_tokens <= reused) {
            saved = checkpoint;
            saved_tokens = checkpoint_tokens;
        }
        std::vector<uint8_t> question;
        if (asked > reused && asked < tokens.size()) {
            if (!read(reused, asked)) return 0;
            question = save_state(s);
            reused = asked;
        }
        if (!read(reused, tokens.size())) return 0;
        __android_log_print(ANDROID_LOG_INFO, "NiteNative", "prompt %d tokens of %d, %zu reused, checkpoint at %zu (%zu KiB)",
            total, context, kept, saved_tokens, saved.size() / 1024);
        s.past = std::move(tokens);
        s.checkpoint = std::move(saved);
        s.checkpoint_tokens = saved_tokens;
        s.asked_tokens = question.empty() ? 0 : asked;
        s.asked = std::move(question);
        return total;
    } catch (...) { fail(env, "Could not format or evaluate the model prompt"); return 0; }
}
/** Reads one more batch of what prepare(ahead) left to read; false when it is all read or was stopped. */
extern "C" JNIEXPORT jboolean JNICALL JNI_METHOD(readAhead)(JNIEnv * env, jobject, jlong id) {
    auto & s = session(id);
    try {
        const size_t from = s.past.size();
        if (s.cancelled || !s.context || from >= s.ahead.size()) return false;
        const size_t to = std::min<size_t>(from + 128, s.ahead.size());
        if (llama_decode(s.context.get(), llama_batch_get_one(s.ahead.data() + from, to - from)) != 0) {
            // As in next(): a stop leaves what was read before this batch usable.
            if (!s.cancelled) forget(s);
            return false;
        }
        s.past.insert(s.past.end(), s.ahead.begin() + from, s.ahead.begin() + to);
        if (to < s.ahead.size()) return true;
        s.checkpoint = save_state(s);
        s.checkpoint_tokens = s.checkpoint.empty() ? 0 : to;
        return false;
    } catch (...) { fail(env, "Could not read ahead"); return false; }
}
extern "C" JNIEXPORT void JNICALL JNI_METHOD(setTrace)(JNIEnv *, jobject, jlong id, jboolean on) { session(id).trace = on; }
extern "C" JNIEXPORT jint JNICALL JNI_METHOD(checkpointTokens)(JNIEnv *, jobject, jlong id) {
    return static_cast<jint>(session(id).checkpoint_tokens);
}
extern "C" JNIEXPORT void JNICALL JNI_METHOD(setSplits)(JNIEnv * env, jobject, jlong id, jintArray splits) {
    std::vector<jint> values(env->GetArrayLength(splits));
    env->GetIntArrayRegion(splits, 0, values.size(), values.data());
    session(id).splits.assign(values.begin(), values.end());
}
extern "C" JNIEXPORT jfloatArray JNICALL JNI_METHOD(traced)(JNIEnv * env, jobject, jlong id) {
    const auto & traced = session(id).traced;
    auto array = env->NewFloatArray(traced.size());
    if (array && !traced.empty()) env->SetFloatArrayRegion(array, 0, traced.size(), traced.data());
    return array;
}
extern "C" JNIEXPORT jint JNICALL JNI_METHOD(outputLimit)(JNIEnv *, jobject, jlong id) {
    return session(id).output_limit;
}
extern "C" JNIEXPORT jbyteArray JNICALL JNI_METHOD(next)(JNIEnv * env, jobject, jlong id) {
    auto & s = session(id);
    try {
        if (s.cancelled || s.remaining <= 0) return nullptr;
        if (s.pending_token != LLAMA_TOKEN_NULL) {
            if (llama_decode(s.context.get(), llama_batch_get_one(&s.pending_token, 1)) != 0) {
                // A stop aborts this decode: what [past] and the checkpoint hold is still in memory, so the next
                // prompt can reuse it (reuse_memory cuts away the aborted token). Only a real failure forgets it.
                if (!s.cancelled) {
                    forget(s);
                    fail(env, "Model token evaluation failed");
                }
                return nullptr;
            }
            s.past.push_back(s.pending_token);
        }
        if (s.cancelled) return nullptr;
        auto token = llama_sampler_sample(s.sampler.get(), s.context.get(), -1);
        if (s.trace) {
            const auto * logits = llama_get_logits_ith(s.context.get(), -1);
            const int n = llama_vocab_n_tokens(llama_model_get_vocab(s.model.get()));
            float first = -INFINITY, second = -INFINITY;
            for (int i = 0; i < n; ++i) {
                if (logits[i] > first) { second = first; first = logits[i]; } else if (logits[i] > second) second = logits[i];
            }
            s.traced.insert(s.traced.end(), {static_cast<float>(token), first, first - second});
        }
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
