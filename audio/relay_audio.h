/* Relay's sound: one song at a time, from a file. The Mac reaches it through relay_audio_jni.c, the iPhone through Swift. */
#ifndef RELAY_AUDIO_H
#define RELAY_AUDIO_H

#include <stdbool.h>
#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

typedef struct relay_audio relay_audio;

/* NULL when there is nothing to play through. */
relay_audio* relay_audio_create(void);
void relay_audio_destroy(relay_audio* audio);

/* The path is UTF-8. */
bool relay_audio_load(relay_audio* audio, const char* path);
bool relay_audio_play(relay_audio* audio);
void relay_audio_pause(relay_audio* audio);
void relay_audio_seek(relay_audio* audio, int64_t ms);
int64_t relay_audio_position(relay_audio* audio);
int64_t relay_audio_duration(relay_audio* audio);
bool relay_audio_ended(relay_audio* audio);
void relay_audio_speed(relay_audio* audio, float speed);
/* From 0 to 1, for Relay alone. */
void relay_audio_volume(relay_audio* audio, float volume);

/* Frames per second of what relay_audio_sound gives. */
int32_t relay_audio_sound_rate(relay_audio* audio);
/* Fills [out] with the newest [frames], left and right in turn, and answers how many there have been in all. */
int64_t relay_audio_sound(relay_audio* audio, int16_t* out, int32_t frames);

#ifdef __cplusplus
}
#endif

#endif
