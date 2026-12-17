package com.caribbeanpr.iptv

import android.util.Xml
import com.caribbeanpr.core.data.EpgProgramEntity
import org.xmlpull.v1.XmlPullParser
import java.io.InputStream
import java.util.Calendar
import java.util.TimeZone

/** Lector de guías XMLTV. Solo guarda programas de canales conocidos y dentro de la ventana pedida. */
object XmltvParser {
    fun parse(
        input: InputStream,
        channelKeys: Set<String>,
        from: Long,
        to: Long,
        onProgram: (EpgProgramEntity) -> Unit,
    ) {
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(input, null)
        var key: String? = null
        var start = 0L
        var stop = 0L
        var title: String? = null
        var desc: String? = null
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "programme" -> {
                        key = parser.getAttributeValue(null, "channel")?.lowercase()
                        start = XmltvTime.parse(parser.getAttributeValue(null, "start")) ?: 0L
                        stop = XmltvTime.parse(parser.getAttributeValue(null, "stop")) ?: 0L
                        title = null
                        desc = null
                    }
                    "title" -> if (key != null && title == null) title = parser.nextText()
                    "desc" -> if (key != null && desc == null) desc = parser.nextText()
                }
                XmlPullParser.END_TAG -> if (parser.name == "programme") {
                    val k = key
                    val t = title
                    if (k != null && t != null && k in channelKeys && stop > from && start < to) {
                        onProgram(EpgProgramEntity(channelKey = k, start = start, stop = stop, title = t, description = desc))
                    }
                    key = null
                }
            }
            event = parser.next()
        }
    }
}

/** Convierte fechas XMLTV ("20241217193000 +0100") a milisegundos UTC. */
object XmltvTime {
    fun parse(raw: String?): Long? {
        val s = raw?.trim() ?: return null
        val digits = s.takeWhile { it.isDigit() }
        if (digits.length < 12) return null
        val year = digits.substring(0, 4).toInt()
        val month = digits.substring(4, 6).toInt()
        val day = digits.substring(6, 8).toInt()
        val hour = digits.substring(8, 10).toInt()
        val minute = digits.substring(10, 12).toInt()
        val second = if (digits.length >= 14) digits.substring(12, 14).toInt() else 0
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(year, month - 1, day, hour, minute, second)
        }
        var millis = cal.timeInMillis
        val rest = s.substring(digits.length).trim()
        if (rest.length >= 5 && (rest[0] == '+' || rest[0] == '-')) {
            val sign = if (rest[0] == '-') -1 else 1
            val oh = rest.substring(1, 3).toIntOrNull() ?: 0
            val om = rest.substring(3, 5).toIntOrNull() ?: 0
            millis -= sign * (oh * 3_600_000L + om * 60_000L)
        }
        return millis
    }
}
