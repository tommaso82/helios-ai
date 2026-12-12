#include <jni.h>
#include <memory>

#include "Logging.h"
#include "MicroWakeWordEngine.h"

static constexpr char LOG_TAG[] = "MicroWakeWord_jni";

static jlong nativeCreate(
    JNIEnv* env, jclass /*clazz*/, jobject modelBuffer, jint sampleRate,
    jint featureStepSizeMs, jfloat probabilityCutoff, jint slidingWindowSize) {

    auto* modelData = static_cast<uint8_t*>(env->GetDirectBufferAddress(modelBuffer));
    if (modelData == nullptr) {
        LOGE(LOG_TAG, "Failed to get direct buffer address from model ByteBuffer");
        return 0;
    }
    jlong modelSize = env->GetDirectBufferCapacity(modelBuffer);
    if (modelSize <= 0) {
        LOGE(LOG_TAG, "Invalid model buffer capacity: %lld", static_cast<long long>(modelSize));
        return 0;
    }

    auto engine = std::make_unique<MicroWakeWordEngine>(
        modelData,
        static_cast<size_t>(modelSize),
        static_cast<int>(sampleRate),
        static_cast<int>(featureStepSizeMs),
        static_cast<float>(probabilityCutoff),
        static_cast<int>(slidingWindowSize)
    );

    if (!engine->isInitialized()) {
        return 0;
    }

    return reinterpret_cast<jlong>(engine.release());
}

static jboolean nativeProcessAudio(
    JNIEnv* env, jclass /*clazz*/, jlong handle, jshortArray samplesArray) {

    if (handle == 0) return JNI_FALSE;

    auto* engine = reinterpret_cast<MicroWakeWordEngine*>(handle);

    jsize numSamples = env->GetArrayLength(samplesArray);
    // GetShortArrayElements may return a direct pointer (zero-copy) or a pinned copy.
    // Either way it avoids a per-call heap allocation on this hot path (called every ~10ms).
    jshort* samples = env->GetShortArrayElements(samplesArray, nullptr);
    if (samples == nullptr) return JNI_FALSE;

    bool detected = engine->processAudio(samples, static_cast<size_t>(numSamples));

    // JNI_ABORT: release without copying back (read-only access)
    env->ReleaseShortArrayElements(samplesArray, samples, JNI_ABORT);

    return detected ? JNI_TRUE : JNI_FALSE;
}

static jfloat nativeLastWindowMean(JNIEnv*, jclass, jlong handle) {
    return handle ? reinterpret_cast<MicroWakeWordEngine*>(handle)->lastWindowMean() : -1.0f;
}

static jint nativeLastIgnoreWindows(JNIEnv*, jclass, jlong handle) {
    return handle ? reinterpret_cast<MicroWakeWordEngine*>(handle)->lastIgnoreWindows() : -100;
}

static void nativeReset(JNIEnv* /*env*/, jclass /*clazz*/, jlong handle) {
    if (handle == 0) return;
    auto* engine = reinterpret_cast<MicroWakeWordEngine*>(handle);
    engine->reset();
}

static void nativeDestroy(JNIEnv* /*env*/, jclass /*clazz*/, jlong handle) {
    if (handle == 0) return;
    auto* engine = reinterpret_cast<MicroWakeWordEngine*>(handle);
    delete engine;
}

static jboolean labReset(JNIEnv*,jclass,jlong handle) {
    return handle && reinterpret_cast<MicroWakeWordEngine*>(handle)->labReset() ? JNI_TRUE : JNI_FALSE;
}
static jintArray labTrace(JNIEnv* env,jclass,jlong handle,jshortArray pcm) {
    if (!handle || !pcm) return nullptr;
    const jsize n=env->GetArrayLength(pcm);
    if(n<=0 || n%160!=0 || n>16000*60) return nullptr;
    auto* e=reinterpret_cast<MicroWakeWordEngine*>(handle);
    e->labTraceMode();
    std::vector<jint> out(n/160,-1);
    jshort frame[160];
    for(jsize i=0;i<n/160;++i) {
        env->GetShortArrayRegion(pcm,i*160,160,frame);
        if(env->ExceptionCheck()) return nullptr;
        (void)e->processAudio(frame,160);
        out[i]=e->labRaw();
    }
    auto a=env->NewIntArray(n/160);
    if(a)env->SetIntArrayRegion(a,0,n/160,out.data());
    return a;
}

static const JNINativeMethod methods[] = {
    {"labReset", "(J)Z", reinterpret_cast<void*>(labReset)},
    {"labTrace", "(J[S)[I", reinterpret_cast<void*>(labTrace)},
    {"nativeCreate", "(Ljava/nio/ByteBuffer;IIFI)J", reinterpret_cast<void*>(nativeCreate)},
    {"nativeProcessAudio", "(J[S)Z", reinterpret_cast<void*>(nativeProcessAudio)},
    {"nativeLastWindowMean", "(J)F", reinterpret_cast<void*>(nativeLastWindowMean)},
    {"nativeLastIgnoreWindows", "(J)I", reinterpret_cast<void*>(nativeLastIgnoreWindows)},
    {"nativeReset", "(J)V", reinterpret_cast<void*>(nativeReset)},
    {"nativeDestroy", "(J)V", reinterpret_cast<void*>(nativeDestroy)},
};

JNIEXPORT jint JNI_OnLoad(JavaVM* vm, void* /*reserved*/) {
    JNIEnv* env;
    if (vm->GetEnv(reinterpret_cast<void**>(&env), JNI_VERSION_1_6) != JNI_OK) {
        return JNI_ERR;
    }

    jclass clazz = env->FindClass("io/homeassistant/companion/android/microwakeword/MicroWakeWord");
    if (clazz == nullptr) {
        LOGE(LOG_TAG, "Failed to find MicroWakeWord class for JNI registration");
        return JNI_ERR;
    }

    if (env->RegisterNatives(clazz, methods, sizeof(methods) / sizeof(methods[0])) != JNI_OK) {
        LOGE(LOG_TAG, "Failed to register native methods");
        return JNI_ERR;
    }

    return JNI_VERSION_1_6;
}
