package com.isycat.dittoprint.export

/** A zip file whose entries are stored as they are, uncompressed, as eufyMake Studio writes its own. */
class StoredZip(private val time: Long) {
    private class Entry(val name: ByteArray, val crc: Int, val size: Int, val at: Int)

    private var held = ByteArray(1 shl 16)
    private var size = 0
    private val entries = ArrayList<Entry>()

    private fun room(more: Int) {
        if (size + more <= held.size) return
        held = held.copyOf(maxOf(held.size * 2, size + more))
    }

    private fun short(value: Int) {
        room(2)
        held[size++] = value.toByte()
        held[size++] = (value ushr 8).toByte()
    }

    private fun int(value: Int) {
        short(value and 0xFFFF)
        short(value ushr 16)
    }

    private fun bytes(from: ByteArray) {
        room(from.size)
        from.copyInto(held, size)
        size += from.size
    }

    /** The date and time as zip files hold them: to two seconds, from 1980 on. */
    private val dosTime: Int
    private val dosDate: Int

    init {
        val seconds = time.floorDiv(1000)
        val day = seconds.floorDiv(86400)
        val inDay = (seconds - day * 86400).toInt()
        // The date of a day counted from 1970, by the calendar's 400-year cycle.
        val shifted = day + 719468
        val era = shifted.floorDiv(146097)
        val dayOfEra = (shifted - era * 146097).toInt()
        val yearOfEra = (dayOfEra - dayOfEra / 1460 + dayOfEra / 36524 - dayOfEra / 146096) / 365
        val dayOfYear = dayOfEra - (365 * yearOfEra + yearOfEra / 4 - yearOfEra / 100)
        val monthFromMarch = (5 * dayOfYear + 2) / 153
        val dayOfMonth = dayOfYear - (153 * monthFromMarch + 2) / 5 + 1
        val month = if (monthFromMarch < 10) monthFromMarch + 3 else monthFromMarch - 9
        val year = (yearOfEra + era * 400).toInt() + (if (month <= 2) 1 else 0)
        dosTime = ((inDay / 3600) shl 11) or ((inDay / 60 % 60) shl 5) or (inDay % 60 / 2)
        dosDate = ((year - 1980).coerceIn(0, 127) shl 9) or (month shl 5) or dayOfMonth
    }

    /** What both of an entry's headers say alike. */
    private fun common(entry: Entry) {
        short(10)
        // Bit 11 says the name is UTF-8; a plain name goes without it.
        short(if (entry.name.any { it < 0 }) 0x800 else 0)
        short(0)
        short(dosTime)
        short(dosDate)
        int(entry.crc)
        int(entry.size)
        int(entry.size)
        short(entry.name.size)
        short(0)
    }

    /** Adds the file [name] holding [content]. A name that ends in a slash is a directory. */
    fun add(name: String, content: ByteArray = ByteArray(0)) {
        val entry = Entry(name.encodeToByteArray(), Crc32.of(content), content.size, size)
        int(0x04034b50)
        common(entry)
        bytes(entry.name)
        bytes(content)
        entries += entry
    }

    /** The finished file. */
    fun end(): ByteArray {
        val directory = size
        for (entry in entries) {
            int(0x02014b50)
            short(10)
            common(entry)
            short(0)
            short(0)
            short(0)
            // A directory is marked as one.
            int(if (entry.name.lastOrNull() == '/'.code.toByte()) 0x10 else 0)
            int(entry.at)
            bytes(entry.name)
        }
        val length = size - directory
        int(0x06054b50)
        short(0)
        short(0)
        short(entries.size)
        short(entries.size)
        int(length)
        int(directory)
        short(0)
        return held.copyOf(size)
    }
}
