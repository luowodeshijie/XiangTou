#include <jni.h>
#include <stdint.h>
#include <stdlib.h>
#include <string.h>

#include "alac/ALACEncoder.h"
#include "alac/ALACAudioTypes.h"

namespace {

const uint32_t kPacketFrames = 352;       // samples per RTP packet
const uint32_t kEncoderFrameSize = 352;   // ALAC container frame length: one full frame per RTP packet
const uint32_t kChannels = 2;
const uint32_t kSampleRate = 44100;
const uint32_t kOutputCapacity = 65536;
const int kEncoderProfiles = 1;

struct EncoderHandle {
    ALACEncoder *encoders[kEncoderProfiles];
    AudioFormatDescription input;
    AudioFormatDescription output;
};

void fill_formats(AudioFormatDescription *input, AudioFormatDescription *output) {
    memset(input, 0, sizeof(*input));
    input->mSampleRate = kSampleRate;
    input->mFormatID = kALACFormatLinearPCM;
    input->mFormatFlags = 1;
    input->mBytesPerPacket = kChannels * 2;
    input->mFramesPerPacket = 1;
    input->mBytesPerFrame = kChannels * 2;
    input->mChannelsPerFrame = kChannels;
    input->mBitsPerChannel = 16;

    memset(output, 0, sizeof(*output));
    output->mSampleRate = kSampleRate;
    output->mFormatID = kALACFormatAppleLossless;
    output->mFormatFlags = 1;
    output->mBytesPerPacket = 0;
    output->mFramesPerPacket = kEncoderFrameSize;
    output->mBytesPerFrame = 0;
    output->mChannelsPerFrame = kChannels;
    output->mBitsPerChannel = 16;
}

}

extern "C" JNIEXPORT jlong JNICALL
Java_com_shengqiong_glow_airplay_AlacCodec_nativeCreate(JNIEnv *, jclass) {
    EncoderHandle *handle = new EncoderHandle();
    for (int i = 0; i < kEncoderProfiles; ++i) {
        handle->encoders[i] = nullptr;
    }
    fill_formats(&handle->input, &handle->output);
    for (int i = 0; i < kEncoderProfiles; ++i) {
        handle->encoders[i] = new ALACEncoder();
        handle->encoders[i]->SetFrameSize(kEncoderFrameSize);
        handle->encoders[i]->SetFastMode(false);
        handle->encoders[i]->SetProfile(i);
        if (handle->encoders[i]->InitializeEncoder(handle->output) != 0) {
            for (int j = 0; j < kEncoderProfiles; ++j) {
                delete handle->encoders[j];
            }
            delete handle;
            return 0;
        }
    }
    return reinterpret_cast<jlong>(handle);
}

extern "C" JNIEXPORT jbyteArray JNICALL
Java_com_shengqiong_glow_airplay_AlacCodec_nativeEncode(JNIEnv *env, jclass,
                                                        jlong ptr, jshortArray pcm) {
    EncoderHandle *handle = reinterpret_cast<EncoderHandle *>(ptr);
    if (handle == nullptr || pcm == nullptr) {
        return nullptr;
    }
    const jsize samples = env->GetArrayLength(pcm);
    if (samples != static_cast<jsize>(kPacketFrames * kChannels)) {
        return nullptr;
    }
    jshort *input = env->GetShortArrayElements(pcm, nullptr);
    if (input == nullptr) {
        return nullptr;
    }
    uint8_t *output = static_cast<uint8_t *>(calloc(kOutputCapacity, 1));
    uint8_t *candidate = static_cast<uint8_t *>(calloc(kOutputCapacity, 1));
    if (output == nullptr || candidate == nullptr) {
        free(output);
        free(candidate);
        env->ReleaseShortArrayElements(pcm, input, JNI_ABORT);
        return nullptr;
    }
    const int32_t inputBytes = static_cast<int32_t>(kPacketFrames * kChannels * 2);
    int32_t bestBytes = inputBytes;
    int32_t status = handle->encoders[0]->Encode(handle->input, handle->output,
                                                 reinterpret_cast<unsigned char *>(input),
                                                 output, &bestBytes);
    if (status == 0 && bestBytes > 0 && bestBytes <= static_cast<int32_t>(kOutputCapacity)) {
        for (int i = 1; i < kEncoderProfiles; ++i) {
            memset(candidate, 0, kOutputCapacity);
            int32_t candidateBytes = inputBytes;
            int32_t candidateStatus = handle->encoders[i]->Encode(
                    handle->input, handle->output,
                    reinterpret_cast<unsigned char *>(input),
                    candidate, &candidateBytes);
            if (candidateStatus == 0 && candidateBytes > 0 &&
                candidateBytes < bestBytes &&
                candidateBytes <= static_cast<int32_t>(kOutputCapacity)) {
                memcpy(output, candidate, candidateBytes);
                bestBytes = candidateBytes;
            }
        }
    }
    env->ReleaseShortArrayElements(pcm, input, JNI_ABORT);
    free(candidate);
    if (status != 0 || bestBytes <= 0 || bestBytes > static_cast<int32_t>(kOutputCapacity)) {
        free(output);
        return nullptr;
    }
    jbyteArray result = env->NewByteArray(bestBytes);
    if (result != nullptr) {
        env->SetByteArrayRegion(result, 0, bestBytes,
                                reinterpret_cast<const jbyte *>(output));
    }
    free(output);
    return result;
}

extern "C" JNIEXPORT void JNICALL
Java_com_shengqiong_glow_airplay_AlacCodec_nativeDestroy(JNIEnv *, jclass, jlong ptr) {
    EncoderHandle *handle = reinterpret_cast<EncoderHandle *>(ptr);
    if (handle == nullptr) {
        return;
    }
    for (int i = 0; i < kEncoderProfiles; ++i) {
        delete handle->encoders[i];
    }
    delete handle;
}
