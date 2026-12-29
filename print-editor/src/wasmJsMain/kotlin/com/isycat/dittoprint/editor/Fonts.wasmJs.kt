package com.isycat.dittoprint.editor

import org.khronos.webgl.Int8Array
import toolkit.ui.WebBytes
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine

@JsFun("(path, done) => fetch(path).then(r => r.ok ? r.arrayBuffer() : null).then(b => done(b ? new Int8Array(b) : null), () => done(null))")
private external fun fetchBytes(path: String, done: (Int8Array?) -> Unit)

internal actual suspend fun fetched(address: String): ByteArray? {
    val answer = suspendCoroutine<Int8Array?> { waiting -> fetchBytes(address) { waiting.resume(it) } }
    return answer?.let { WebBytes.kotlin(it) }
}

internal actual suspend fun beside(path: String): ByteArray? = fetched(path)

internal actual suspend fun keptFont(name: String): ByteArray? = null

internal actual suspend fun keepFont(name: String, bytes: ByteArray) {}

internal actual suspend fun keptFonts(): List<String> = emptyList()
