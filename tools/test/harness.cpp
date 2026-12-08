#include "codec/ALACDecoder.h"
#include "codec/ALACBitUtilities.h"
#include <cstdio>
#include <cstdint>
#include <cstdlib>
#include <vector>

static void put32(uint8_t *p, uint32_t v) {
    p[0] = v >> 24; p[1] = v >> 16; p[2] = v >> 8; p[3] = v;
}

int main(int argc, char **argv) {
    if (argc < 2) { fprintf(stderr, "usage: %s frames.bin [out.pcm]\n", argv[0]); return 1; }
    FILE *in = fopen(argv[1], "rb");
    if (!in) { perror("open in"); return 1; }
    FILE *out = argc > 2 ? fopen(argv[2], "wb") : stdout;
    if (!out) { perror("open out"); return 1; }

    uint8_t cookie[24] = {0};
    put32(cookie + 0, 352);      
    cookie[4] = 0;               
    cookie[5] = 16;              
    cookie[6] = 40;              
    cookie[7] = 10;              
    cookie[8] = 14;              
    cookie[9] = 2;               
    cookie[10] = 0; cookie[11] = 255;  
    put32(cookie + 12, 0);       
    put32(cookie + 16, 0);       
    put32(cookie + 20, 44100);   

    ALACDecoder decoder;
    int32_t st = decoder.Init(cookie, sizeof(cookie));
    if (st != 0) { fprintf(stderr, "Init failed %d\n", st); return 2; }

    std::vector<int16_t> pcm(352 * 2);
    uint32_t len;
    int frames = 0;
    while (fread(&len, 4, 1, in) == 1) {
        std::vector<uint8_t> buf(len);
        if (fread(buf.data(), 1, len, in) != len) { fprintf(stderr, "short read\n"); return 3; }
        BitBuffer bits;
        BitBufferInit(&bits, buf.data(), len);
        uint32_t outSamples = 0;
        st = decoder.Decode(&bits, (uint8_t *) pcm.data(), 352, 2, &outSamples);
        if (st != 0) { fprintf(stderr, "decode error %d at frame %d (len=%u)\n", st, frames, len); return 4; }
        if (outSamples != 352) {
            fprintf(stderr, "bad frame %d: samples=%u\n", frames, outSamples);
            return 5;
        }
        fwrite(pcm.data(), 2, 352 * 2, out);
        frames++;
    }
    fclose(in);
    if (out != stdout) fclose(out);
    fprintf(stderr, "decoded %d frames OK\n", frames);
    return 0;
}
