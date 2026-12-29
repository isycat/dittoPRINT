#include "ditto_avif.h"

#include <stdlib.h>
#include <string.h>

#include "avif/avif.h"

/* The pixels of rgb within crop, turned anticlockwise by turns quarters, then mirrored across axis where that is 0 or 1. */
static uint8_t *turned(const avifRGBImage *rgb, avifCropRect crop, int turns, int axis, uint32_t *width, uint32_t *height) {
    const uint32_t w = turns & 1 ? crop.height : crop.width;
    const uint32_t h = turns & 1 ? crop.width : crop.height;
    uint8_t *out = malloc((size_t)w * h * 4);
    if (!out) return NULL;
    for (uint32_t row = 0; row < h; row++) {
        const uint32_t y = axis == 0 ? h - 1 - row : row;
        for (uint32_t column = 0; column < w; column++) {
            const uint32_t x = axis == 1 ? w - 1 - column : column;
            uint32_t fromX, fromY;
            switch (turns) {
                case 1: fromX = crop.width - 1 - y; fromY = x; break;
                case 2: fromX = crop.width - 1 - x; fromY = crop.height - 1 - y; break;
                case 3: fromX = y; fromY = crop.height - 1 - x; break;
                default: fromX = x; fromY = y;
            }
            memcpy(out + ((size_t)row * w + column) * 4, rgb->pixels + (size_t)(crop.y + fromY) * rgb->rowBytes + (size_t)(crop.x + fromX) * 4, 4);
        }
    }
    *width = w;
    *height = h;
    return out;
}

uint8_t *ditto_avif_read(const uint8_t *data, size_t size, int threads, uint32_t *width, uint32_t *height, const char **problem) {
    avifDecoder *decoder = avifDecoderCreate();
    if (!decoder) {
        *problem = avifResultToString(AVIF_RESULT_OUT_OF_MEMORY);
        return NULL;
    }
    decoder->maxThreads = threads;
    decoder->ignoreExif = AVIF_TRUE;
    decoder->ignoreXMP = AVIF_TRUE;
    /* Files that break a rule but can be shown are shown, as browsers do. */
    decoder->strictFlags = AVIF_STRICT_DISABLED;

    uint8_t *out = NULL;
    avifRGBImage rgb;
    memset(&rgb, 0, sizeof(rgb));
    avifResult result = avifDecoderSetIOMemory(decoder, data, size);
    if (result == AVIF_RESULT_OK) result = avifDecoderParse(decoder);
    if (result == AVIF_RESULT_OK) result = avifDecoderNextImage(decoder);
    if (result == AVIF_RESULT_OK) {
        const avifImage *image = decoder->image;
        avifRGBImageSetDefaults(&rgb, image);
        rgb.format = AVIF_RGB_FORMAT_RGBA;
        rgb.depth = 8;
        rgb.maxThreads = threads;
        result = avifRGBImageAllocatePixels(&rgb);
        if (result == AVIF_RESULT_OK) result = avifImageYUVToRGB(image, &rgb);
        if (result == AVIF_RESULT_OK) {
            avifCropRect crop = { 0, 0, image->width, image->height };
            avifDiagnostics why;
            if (image->transformFlags & AVIF_TRANSFORM_CLAP && !avifCropRectFromCleanApertureBox(&crop, &image->clap, image->width, image->height, &why)) {
                crop = (avifCropRect) { 0, 0, image->width, image->height };
            }
            const int turns = image->transformFlags & AVIF_TRANSFORM_IROT ? image->irot.angle & 3 : 0;
            const int axis = image->transformFlags & AVIF_TRANSFORM_IMIR ? image->imir.axis : -1;
            out = turned(&rgb, crop, turns, axis, width, height);
            if (!out) result = AVIF_RESULT_OUT_OF_MEMORY;
        }
    }
    avifRGBImageFreePixels(&rgb);
    avifDecoderDestroy(decoder);
    *problem = avifResultToString(result);
    return out;
}

void ditto_avif_free(uint8_t *pixels) {
    free(pixels);
}
