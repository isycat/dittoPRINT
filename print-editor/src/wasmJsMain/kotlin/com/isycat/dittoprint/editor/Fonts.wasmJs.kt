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

// Fetched fonts are kept in the browser's cache storage, which a page has only over https or on this computer.
@JsFun("(name, done) => { try { caches.open('print-fonts').then(c => c.match(name)).then(r => r ? r.arrayBuffer() : null).then(b => done(b ? new Int8Array(b) : null)).catch(() => done(null)) } catch (e) { done(null) } }")
private external fun cached(name: String, done: (Int8Array?) -> Unit)

@JsFun("(name, bytes, done) => { try { caches.open('print-fonts').then(c => c.put(name, new Response(bytes))).then(() => done(), () => done()) } catch (e) { done() } }")
private external fun cache(name: String, bytes: Int8Array, done: () -> Unit)

@JsFun("(done) => { try { caches.open('print-fonts').then(c => c.keys()).then(all => done(all.map(r => decodeURIComponent(r.url.split('/').pop())).join('\\n'))).catch(() => done('')) } catch (e) { done('') } }")
private external fun cachedNames(done: (String) -> Unit)

internal actual suspend fun keptFont(name: String): ByteArray? {
    val answer = suspendCoroutine<Int8Array?> { waiting -> cached(name) { waiting.resume(it) } }
    return answer?.let { WebBytes.kotlin(it) }
}

internal actual suspend fun keepFont(name: String, bytes: ByteArray) = suspendCoroutine { waiting -> cache(name, WebBytes.toPage(bytes)) { waiting.resume(Unit) } }

internal actual suspend fun keptFonts(): List<String> = suspendCoroutine { waiting -> cachedNames { waiting.resume(it) } }.split('\n').filter { it.isNotEmpty() }
