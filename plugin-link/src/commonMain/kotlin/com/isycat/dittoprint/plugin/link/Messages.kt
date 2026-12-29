@file:Suppress("MagicNumber") // The numbers name the shapes in a message.

package com.isycat.dittoprint.plugin.link

import com.isycat.dittoprint.export.Pixels
import com.isycat.dittoprint.model.LayerRole
import com.isycat.dittoprint.model.Length
import com.isycat.dittoprint.model.Size
import com.isycat.dittoprint.plugin.JobLayer
import com.isycat.dittoprint.plugin.JobSide
import com.isycat.dittoprint.plugin.LayerUse
import com.isycat.dittoprint.plugin.NumberSetting
import com.isycat.dittoprint.plugin.PickSetting
import com.isycat.dittoprint.plugin.PluginSetting
import com.isycat.dittoprint.plugin.Share
import com.isycat.dittoprint.plugin.SheetLimit
import com.isycat.editormodule.services.MessageReader
import com.isycat.editormodule.services.MessageWriter

internal fun MessageWriter.double(value: Double) = long(value.toRawBits())
internal fun MessageReader.double(): Double = Double.fromBits(long())

internal fun MessageWriter.length(value: Length) = double(value.mm)
internal fun MessageReader.length() = Length(double())

internal fun MessageWriter.size(value: Size) {
    length(value.width)
    length(value.height)
}
internal fun MessageReader.size() = Size(length(), length())

internal fun <T : Any> MessageWriter.maybe(value: T?, write: MessageWriter.(T) -> Unit) {
    boolean(value != null)
    if (value != null) write(value)
}
internal fun <T : Any> MessageReader.maybe(read: MessageReader.() -> T): T? = if (boolean()) read() else null

internal fun MessageWriter.role(value: LayerRole) = string(value.name)
internal fun MessageReader.role() = LayerRole.valueOf(string())

internal fun MessageWriter.strings(values: Map<String, String>) = list(values.entries.toList()) {
    string(it.key)
    string(it.value)
}
internal fun MessageReader.strings(): Map<String, String> = list { string() to string() }.toMap()

internal fun MessageWriter.use(value: LayerUse) {
    string(value.id)
    string(value.label)
    boolean(value.printed)
    maybe(value.tint) { int(it) }
}
internal fun MessageReader.use() = LayerUse(string(), string(), boolean(), maybe { int() })

internal fun MessageWriter.setting(value: PluginSetting) {
    int(if (value is NumberSetting) 0 else 1)
    string(value.id)
    string(value.label)
    when (value) {
        is NumberSetting -> {
            double(value.default)
            string(value.unit)
            double(value.least)
            double(value.most)
            int(value.decimals)
        }
        is PickSetting -> {
            list(value.options) {
                string(it.first)
                string(it.second)
            }
            string(value.default)
            strings(value.withUse)
        }
    }
}
internal fun MessageReader.setting(): PluginSetting = when (val kind = int()) {
    0 -> NumberSetting(string(), string(), double(), string(), double(), double(), int())
    1 -> PickSetting(string(), string(), list { string() to string() }, string(), strings())
    else -> error("the setting $kind is not known")
}

internal fun MessageWriter.limit(value: SheetLimit) {
    size(value.size)
    string(value.of)
}
internal fun MessageReader.limit() = SheetLimit(size(), string())

internal fun MessageWriter.layer(value: JobLayer) {
    string(value.id)
    string(value.name)
    role(value.role)
    string(value.use)
    maybe(value.height) { length(it) }
}
internal fun MessageReader.layer() = JobLayer(string(), string(), role(), string(), maybe { length() })

internal fun MessageWriter.side(value: JobSide) {
    string(value.name)
    string(value.suffix)
    size(value.size)
    list(value.layers.toList()) { string(it) }
}
internal fun MessageReader.side() = JobSide(string(), string(), size(), list { string() }.toSet())

internal fun MessageWriter.share(value: Share) {
    double(value.from.toDouble())
    double(value.until.toDouble())
}
internal fun MessageReader.share() = Share(double().toFloat(), double().toFloat())

internal fun MessageWriter.pixels(value: Pixels) {
    int(value.width)
    int(value.height)
    bytes(value.rgba)
}
internal fun MessageReader.pixels() = Pixels(int(), int(), bytes())
