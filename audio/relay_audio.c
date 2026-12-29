#define MINIAUDIO_IMPLEMENTATION
#include "miniaudio.h"
#include "relay_audio.h"
#include <stdlib.h>
#include <string.h>

#ifdef __APPLE__
#include <AudioToolbox/AudioToolbox.h>

/* AAC and Apple Lossless, which miniaudio doesn't read: the system decodes them from the file kept in memory. */
typedef struct {
    ma_data_source_base base;
    unsigned char* bytes;
    SInt64 size;
    AudioFileID file;
    ExtAudioFileRef reader;
    ma_uint32 channels;
    ma_uint32 rate;
    ma_uint64 length;
    ma_uint64 cursor;
} system_source;

static OSStatus source_bytes(void* data, SInt64 position, UInt32 count, void* buffer, UInt32* read) {
    system_source* source = data;
    SInt64 left = source->size - position;
    *read = position < 0 || left <= 0 ? 0 : (left < count ? (UInt32)left : count);
    if (*read > 0) memcpy(buffer, source->bytes + position, *read);
    return noErr;
}

static SInt64 source_size(void* data) { return ((system_source*)data)->size; }

static ma_result source_read(ma_data_source* data, void* out, ma_uint64 wanted, ma_uint64* read) {
    system_source* source = data;
    ma_uint64 done = 0;
    while (done < wanted) {
        ma_uint64 left = wanted - done;
        UInt32 frames = left > 4096 ? 4096 : (UInt32)left;
        AudioBufferList list;
        list.mNumberBuffers = 1;
        list.mBuffers[0].mNumberChannels = source->channels;
        list.mBuffers[0].mDataByteSize = frames * source->channels * sizeof(float);
        list.mBuffers[0].mData = (float*)out + done * source->channels;
        if (ExtAudioFileRead(source->reader, &frames, &list) != noErr || frames == 0) break;
        done += frames;
    }
    source->cursor += done;
    if (read != NULL) *read = done;
    return done == 0 ? MA_AT_END : MA_SUCCESS;
}

static ma_result source_seek(ma_data_source* data, ma_uint64 frame) {
    system_source* source = data;
    if (ExtAudioFileSeek(source->reader, (SInt64)frame) != noErr) return MA_BAD_SEEK;
    source->cursor = frame;
    return MA_SUCCESS;
}

static ma_result source_format(ma_data_source* data, ma_format* format, ma_uint32* channels, ma_uint32* rate, ma_channel* map, size_t capacity) {
    system_source* source = data;
    if (format != NULL) *format = ma_format_f32;
    if (channels != NULL) *channels = source->channels;
    if (rate != NULL) *rate = source->rate;
    if (map != NULL) ma_channel_map_init_standard(ma_standard_channel_map_default, map, capacity, source->channels);
    return MA_SUCCESS;
}

static ma_result source_cursor(ma_data_source* data, ma_uint64* cursor) { *cursor = ((system_source*)data)->cursor; return MA_SUCCESS; }
static ma_result source_length(ma_data_source* data, ma_uint64* length) { *length = ((system_source*)data)->length; return MA_SUCCESS; }

static ma_data_source_vtable source_calls = { source_read, source_seek, source_format, source_cursor, source_length, NULL, 0 };

static void source_close(system_source* source) {
    if (source == NULL) return;
    if (source->reader != NULL) ExtAudioFileDispose(source->reader);
    if (source->file != NULL) AudioFileClose(source->file);
    ma_data_source_uninit(&source->base);
    free(source->bytes);
    free(source);
}

static system_source* source_open(const char* path) {
    system_source* source = calloc(1, sizeof(system_source));
    if (source == NULL) return NULL;
    ma_data_source_config config = ma_data_source_config_init();
    config.vtable = &source_calls;
    ma_data_source_init(&config, &source->base);

    FILE* file = fopen(path, "rb");
    if (file != NULL) {
        if (fseeko(file, 0, SEEK_END) == 0) source->size = ftello(file);
        rewind(file);
        source->bytes = source->size > 0 ? malloc((size_t)source->size) : NULL;
        if (source->bytes != NULL && fread(source->bytes, 1, (size_t)source->size, file) != (size_t)source->size) source->size = 0;
        fclose(file);
    }
    AudioStreamBasicDescription stream = {0};
    AudioStreamBasicDescription plain = {0};
    UInt32 size = sizeof(stream);
    SInt64 frames = 0;
    if (source->bytes == NULL || source->size == 0 ||
        AudioFileOpenWithCallbacks(source, source_bytes, NULL, source_size, NULL, 0, &source->file) != noErr ||
        ExtAudioFileWrapAudioFileID(source->file, false, &source->reader) != noErr ||
        ExtAudioFileGetProperty(source->reader, kExtAudioFileProperty_FileDataFormat, &size, &stream) != noErr ||
        stream.mSampleRate <= 0 || stream.mChannelsPerFrame == 0 || stream.mChannelsPerFrame > MA_MAX_CHANNELS) {
        source_close(source);
        return NULL;
    }
    plain.mSampleRate = stream.mSampleRate;
    plain.mFormatID = kAudioFormatLinearPCM;
    plain.mFormatFlags = kAudioFormatFlagIsFloat | kAudioFormatFlagIsPacked | kAudioFormatFlagsNativeEndian;
    plain.mBitsPerChannel = 32;
    plain.mChannelsPerFrame = stream.mChannelsPerFrame;
    plain.mFramesPerPacket = 1;
    plain.mBytesPerFrame = plain.mBytesPerPacket = 4 * stream.mChannelsPerFrame;
    source->channels = stream.mChannelsPerFrame;
    source->rate = (ma_uint32)stream.mSampleRate;
    size = sizeof(frames);
    if (ExtAudioFileSetProperty(source->reader, kExtAudioFileProperty_ClientDataFormat, sizeof(plain), &plain) != noErr ||
        ExtAudioFileGetProperty(source->reader, kExtAudioFileProperty_FileLengthFrames, &size, &frames) != noErr || frames <= 0) {
        source_close(source);
        return NULL;
    }
    source->length = (ma_uint64)frames;
    return source;
}
#endif

/* The last moments of sound, for the pictures of the music. A power of two. */
#define HEARD_FRAMES 16384

struct relay_audio {
    ma_context context;
    ma_bool32 has_context;
    ma_engine engine;
    ma_sound sound;
    ma_bool32 has_sound;
    ma_uint32 rate;
    ma_uint64 length;
    float speed;
    ma_atomic_float volume;
    float heard_volume;
    short heard[HEARD_FRAMES * 2];
    ma_atomic_uint64 heard_total;
#ifdef __APPLE__
    system_source* source;
#endif
};

/* Keeps what is about to sound, then applies Relay's own volume, so the pictures don't shrink with it. */
static void on_sound(void* data, float* frames, ma_uint64 count) {
    relay_audio* audio = data;
    ma_uint32 channels = ma_engine_get_channels(&audio->engine);
    ma_uint64 total = ma_atomic_uint64_get(&audio->heard_total);
    float volume = audio->heard_volume;
    float step = count == 0 ? 0 : (ma_atomic_float_get(&audio->volume) - volume) / count;
    for (ma_uint64 frame = 0; frame < count; frame++) {
        float* sample = frames + frame * channels;
        short* kept = audio->heard + ((total + frame) % HEARD_FRAMES) * 2;
        kept[0] = (short)(ma_clamp(sample[0], -1.0f, 1.0f) * 32767);
        kept[1] = (short)(ma_clamp(sample[channels > 1 ? 1 : 0], -1.0f, 1.0f) * 32767);
        volume += step;
        for (ma_uint32 channel = 0; channel < channels; channel++) sample[channel] *= volume;
    }
    audio->heard_volume = volume;
    ma_atomic_uint64_set(&audio->heard_total, total + count);
}

static void unload(relay_audio* audio) {
    if (audio->has_sound) ma_sound_uninit(&audio->sound);
    audio->has_sound = MA_FALSE;
#ifdef __APPLE__
    source_close(audio->source);
    audio->source = NULL;
#endif
}

#define WITHOUT_SOUND(audio) ((audio) == NULL || !(audio)->has_sound)

#ifdef MA_APPLE_MOBILE
/*
 * On an iPhone the app itself says when Relay takes over the sound, so that opening Relay doesn't stop what another app plays.
 * miniaudio leaves the audio session alone, and the device runs only while a song does.
 */
static ma_result open_context(ma_context* context) {
    ma_context_config config = ma_context_config_init();
    config.coreaudio.sessionCategory = ma_ios_session_category_none;
    config.coreaudio.noAudioSessionActivate = MA_TRUE;
    config.coreaudio.noAudioSessionDeactivate = MA_TRUE;
    return ma_context_init(NULL, 0, &config, context);
}

/* With the screen off, iOS asks for 4096 frames at a time. An audio unit that allows fewer goes silent then. */
static bool allow_long_slices(ma_engine* engine) {
    AudioUnit unit = (AudioUnit)ma_engine_get_device(engine)->coreaudio.audioUnitPlayback;
    UInt32 frames = 0;
    UInt32 size = sizeof(frames);
    if (AudioUnitGetProperty(unit, kAudioUnitProperty_MaximumFramesPerSlice, kAudioUnitScope_Global, 0, &frames, &size) != noErr) return false;
    if (frames >= 4096) return true;
    frames = 4096;
    if (AudioUnitUninitialize(unit) != noErr) return false;
    OSStatus set = AudioUnitSetProperty(unit, kAudioUnitProperty_MaximumFramesPerSlice, kAudioUnitScope_Global, 0, &frames, sizeof(frames));
    return AudioUnitInitialize(unit) == noErr && set == noErr;
}
#endif

relay_audio* relay_audio_create(void) {
    relay_audio* audio = calloc(1, sizeof(relay_audio));
    if (audio == NULL) return NULL;
    audio->speed = 1;
    audio->heard_volume = 1;
    ma_atomic_float_set(&audio->volume, 1);
    ma_engine_config config = ma_engine_config_init();
    config.onProcess = on_sound;
    config.pProcessUserData = audio;
    /* For computers without a sound card, such as the ones that run the tests. */
    if (getenv("RELAY_AUDIO_NULL") != NULL) {
        ma_backend none = ma_backend_null;
        audio->has_context = ma_context_init(&none, 1, NULL, &audio->context) == MA_SUCCESS;
    }
#ifdef MA_APPLE_MOBILE
    else audio->has_context = open_context(&audio->context) == MA_SUCCESS;
    config.noAutoStart = MA_TRUE;
#endif
    if (audio->has_context) config.pContext = &audio->context;
    if (ma_engine_init(&config, &audio->engine) != MA_SUCCESS) {
        if (audio->has_context) ma_context_uninit(&audio->context);
        free(audio);
        return NULL;
    }
#ifdef MA_APPLE_MOBILE
    if (audio->context.backend == ma_backend_coreaudio && !allow_long_slices(&audio->engine)) {
        relay_audio_destroy(audio);
        return NULL;
    }
#endif
    return audio;
}

void relay_audio_destroy(relay_audio* audio) {
    if (audio == NULL) return;
    unload(audio);
    ma_engine_uninit(&audio->engine);
    if (audio->has_context) ma_context_uninit(&audio->context);
    free(audio);
}

bool relay_audio_load(relay_audio* audio, const char* path) {
    if (audio == NULL || path == NULL) return false;
    unload(audio);
    ma_uint32 flags = MA_SOUND_FLAG_NO_SPATIALIZATION;
    audio->has_sound = ma_sound_init_from_file(&audio->engine, path, flags, NULL, NULL, &audio->sound) == MA_SUCCESS;
#ifdef __APPLE__
    if (!audio->has_sound && (audio->source = source_open(path)) != NULL) {
        audio->has_sound = ma_sound_init_from_data_source(&audio->engine, audio->source, flags, NULL, &audio->sound) == MA_SUCCESS;
        if (!audio->has_sound) unload(audio);
    }
#endif
    if (!audio->has_sound) return false;
    audio->rate = 0;
    audio->length = 0;
    ma_sound_get_data_format(&audio->sound, NULL, NULL, &audio->rate, NULL, 0);
    /* Counted once: for an MP3 this reads through the whole file. */
    ma_sound_get_length_in_pcm_frames(&audio->sound, &audio->length);
    if (audio->rate == 0) { unload(audio); return false; }
    ma_sound_set_pitch(&audio->sound, audio->speed);
    return true;
}

bool relay_audio_play(relay_audio* audio) {
    if (WITHOUT_SOUND(audio)) return false;
#ifdef MA_APPLE_MOBILE
    if (ma_engine_start(&audio->engine) != MA_SUCCESS) return false;
#endif
    return ma_sound_start(&audio->sound) == MA_SUCCESS;
}

void relay_audio_pause(relay_audio* audio) {
    if (audio == NULL) return;
    if (audio->has_sound) ma_sound_stop(&audio->sound);
#ifdef MA_APPLE_MOBILE
    ma_engine_stop(&audio->engine);
#endif
}

void relay_audio_seek(relay_audio* audio, int64_t ms) {
    if (WITHOUT_SOUND(audio)) return;
    ma_sound_seek_to_pcm_frame(&audio->sound, (ma_uint64)ms * audio->rate / 1000);
    /* A sound that reached its end would otherwise start over from the beginning. */
    ma_atomic_exchange_32(&audio->sound.atEnd, MA_FALSE);
}

int64_t relay_audio_position(relay_audio* audio) {
    ma_uint64 frame = 0;
    if (WITHOUT_SOUND(audio)) return 0;
    ma_sound_get_cursor_in_pcm_frames(&audio->sound, &frame);
    return (int64_t)(frame * 1000 / audio->rate);
}

int64_t relay_audio_duration(relay_audio* audio) {
    return WITHOUT_SOUND(audio) ? 0 : (int64_t)(audio->length * 1000 / audio->rate);
}

bool relay_audio_ended(relay_audio* audio) {
    return !WITHOUT_SOUND(audio) && ma_sound_at_end(&audio->sound);
}

void relay_audio_speed(relay_audio* audio, float speed) {
    if (audio == NULL) return;
    audio->speed = speed;
    if (audio->has_sound) ma_sound_set_pitch(&audio->sound, speed);
}

void relay_audio_volume(relay_audio* audio, float volume) {
    if (audio != NULL) ma_atomic_float_set(&audio->volume, volume);
}

int32_t relay_audio_sound_rate(relay_audio* audio) {
    return audio == NULL ? 0 : (int32_t)ma_engine_get_sample_rate(&audio->engine);
}

int64_t relay_audio_sound(relay_audio* audio, int16_t* out, int32_t frames) {
    if (audio == NULL || frames <= 0) return 0;
    ma_uint64 total = ma_atomic_uint64_get(&audio->heard_total);
    ma_uint64 wanted = (ma_uint64)frames;
    if (wanted > total || wanted > HEARD_FRAMES / 2) return 0;
    ma_uint64 first = (total - wanted) % HEARD_FRAMES;
    ma_uint64 straight = ma_min(wanted, HEARD_FRAMES - first);
    memcpy(out, audio->heard + first * 2, (size_t)straight * 2 * sizeof(short));
    if (straight < wanted) memcpy(out + straight * 2, audio->heard, (size_t)(wanted - straight) * 2 * sizeof(short));
    return (int64_t)total;
}
