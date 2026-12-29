/* What NativeAudio.kt calls, handed on to audio/relay_audio.c. */
#include "relay_audio.h"
#include <jni.h>

#define CALL(type, name) JNIEXPORT type JNICALL Java_dev_relay_music_desktop_NativeAudio_##name
#define AUDIO(handle) ((relay_audio*)(handle))

CALL(jlong, create)(JNIEnv* env, jobject self) { return (jlong)relay_audio_create(); }
CALL(void, destroy)(JNIEnv* env, jobject self, jlong handle) { relay_audio_destroy(AUDIO(handle)); }

/* The path comes as UTF-8 with a closing zero, because JNI's own text differs from it for some characters. */
CALL(jboolean, load)(JNIEnv* env, jobject self, jlong handle, jbyteArray path) {
    jbyte* name = (*env)->GetByteArrayElements(env, path, NULL);
    if (name == NULL) return JNI_FALSE;
    bool loaded = relay_audio_load(AUDIO(handle), (const char*)name);
    (*env)->ReleaseByteArrayElements(env, path, name, JNI_ABORT);
    return loaded ? JNI_TRUE : JNI_FALSE;
}

CALL(void, play)(JNIEnv* env, jobject self, jlong handle) { relay_audio_play(AUDIO(handle)); }
CALL(void, pause)(JNIEnv* env, jobject self, jlong handle) { relay_audio_pause(AUDIO(handle)); }
CALL(void, seek)(JNIEnv* env, jobject self, jlong handle, jlong ms) { relay_audio_seek(AUDIO(handle), ms); }
CALL(jlong, position)(JNIEnv* env, jobject self, jlong handle) { return relay_audio_position(AUDIO(handle)); }
CALL(jlong, duration)(JNIEnv* env, jobject self, jlong handle) { return relay_audio_duration(AUDIO(handle)); }
CALL(jboolean, ended)(JNIEnv* env, jobject self, jlong handle) { return relay_audio_ended(AUDIO(handle)) ? JNI_TRUE : JNI_FALSE; }
CALL(void, speed)(JNIEnv* env, jobject self, jlong handle, jfloat speed) { relay_audio_speed(AUDIO(handle), speed); }
CALL(void, volume)(JNIEnv* env, jobject self, jlong handle, jfloat volume) { relay_audio_volume(AUDIO(handle), volume); }
CALL(jint, soundRate)(JNIEnv* env, jobject self, jlong handle) { return relay_audio_sound_rate(AUDIO(handle)); }

CALL(jlong, sound)(JNIEnv* env, jobject self, jlong handle, jshortArray out) {
    jshort* frames = (*env)->GetShortArrayElements(env, out, NULL);
    if (frames == NULL) return 0;
    jlong total = relay_audio_sound(AUDIO(handle), frames, (*env)->GetArrayLength(env, out) / 2);
    (*env)->ReleaseShortArrayElements(env, out, frames, 0);
    return total;
}
