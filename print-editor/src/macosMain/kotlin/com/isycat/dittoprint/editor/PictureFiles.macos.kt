package com.isycat.dittoprint.editor

import com.isycat.dittoprint.export.Pixels
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import platform.CoreFoundation.CFDataCreate
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFDictionarySetValue
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.kCFBooleanTrue
import platform.CoreFoundation.kCFTypeDictionaryKeyCallBacks
import platform.CoreFoundation.kCFTypeDictionaryValueCallBacks
import platform.CoreGraphics.CGBitmapContextCreate
import platform.CoreGraphics.CGColorSpaceCreateWithName
import platform.CoreGraphics.CGColorSpaceRelease
import platform.CoreGraphics.CGContextDrawImage
import platform.CoreGraphics.CGContextRelease
import platform.CoreGraphics.CGImageAlphaInfo
import platform.CoreGraphics.CGImageGetHeight
import platform.CoreGraphics.CGImageGetWidth
import platform.CoreGraphics.CGImageRef
import platform.CoreGraphics.CGImageRelease
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.kCGColorSpaceSRGB
import platform.ImageIO.CGImageSourceCreateThumbnailAtIndex
import platform.ImageIO.CGImageSourceCreateWithData
import platform.ImageIO.kCGImageSourceCreateThumbnailFromImageAlways
import platform.ImageIO.kCGImageSourceCreateThumbnailWithTransform

// macOS reads the format itself since version 13.
@OptIn(ExperimentalForeignApi::class)
internal actual suspend fun avifPixels(bytes: ByteArray): Pixels {
    val image = requireNotNull(turnedImage(bytes)) { "The AVIF picture could not be read" }
    try {
        return drawn(image)
    } finally {
        CGImageRelease(image)
    }
}

/** The picture in the file [bytes] at its full size, turned as the file says, which only a thumbnail is; one without a size given is whole. */
@OptIn(ExperimentalForeignApi::class)
private fun turnedImage(bytes: ByteArray): CGImageRef? {
    val data = bytes.usePinned { CFDataCreate(null, it.addressOf(0).reinterpret(), bytes.size.convert()) } ?: return null
    val source = CGImageSourceCreateWithData(data, null)
    CFRelease(data)
    if (source == null) return null
    val options = CFDictionaryCreateMutable(null, 2, kCFTypeDictionaryKeyCallBacks.ptr, kCFTypeDictionaryValueCallBacks.ptr)
    CFDictionarySetValue(options, kCGImageSourceCreateThumbnailFromImageAlways, kCFBooleanTrue)
    CFDictionarySetValue(options, kCGImageSourceCreateThumbnailWithTransform, kCFBooleanTrue)
    val image = CGImageSourceCreateThumbnailAtIndex(source, 0u, options)
    CFRelease(options)
    CFRelease(source)
    return image
}

@OptIn(ExperimentalForeignApi::class)
private fun drawn(image: CGImageRef): Pixels {
    val width = CGImageGetWidth(image).toInt()
    val height = CGImageGetHeight(image).toInt()
    val rgba = ByteArray(width * height * 4)
    val space = CGColorSpaceCreateWithName(kCGColorSpaceSRGB)
    rgba.usePinned {
        val context = CGBitmapContextCreate(it.addressOf(0), width.convert(), height.convert(), 8u, (width * 4).convert(), space, CGImageAlphaInfo.kCGImageAlphaPremultipliedLast.value)
        CGContextDrawImage(context, CGRectMake(0.0, 0.0, width.toDouble(), height.toDouble()), image)
        CGContextRelease(context)
    }
    CGColorSpaceRelease(space)
    // What was drawn has its colours multiplied by their alpha.
    for (at in rgba.indices step 4) {
        val alpha = rgba[at + 3].toInt() and 0xFF
        if (alpha in 1..254) for (channel in at until at + 3) rgba[channel] = (((rgba[channel].toInt() and 0xFF) * 255 + alpha / 2) / alpha).coerceAtMost(255).toByte()
    }
    return Pixels(width, height, rgba)
}
