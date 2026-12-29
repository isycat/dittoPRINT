#pragma once

#include <stddef.h>
#include <stdint.h>

/*
 * Reads the still picture, or the first of a sequence, in the AVIF file data, cropped, turned and mirrored as the file says.
 * Gives its pixels as red, green, blue and alpha, not premultiplied, a byte each, to be freed with ditto_avif_free; NULL
 * where it cannot be read, with the reason in problem, which lives as long as the program.
 */
uint8_t *ditto_avif_read(const uint8_t *data, size_t size, int threads, uint32_t *width, uint32_t *height, const char **problem);

void ditto_avif_free(uint8_t *pixels);
