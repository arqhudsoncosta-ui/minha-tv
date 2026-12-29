package app.tiviate.core.match

/**
 * What a channel of a "Jogos do Dia" group carries, read from its name: the sides, the kick-off as the provider wrote it
 * and what is left for a name. Providers write them every which way ("16:00 | Flamengo x Palmeiras FHD", "BRASILEIRÃO:
 * Santos vs Bahia - 21h30"), so everything is optional.
 */
data class MatchName(val home: String?, val away: String?, val minuteOfDay: Int?, val title: String) {
    companion object {
        private val TIME = Regex("""(?<!\d)([01]?\d|2[0-3])\s?(?:[:hH]\s?([0-5]\d)|[hH])(?![\d\p{L}])""")
        private val DATE = Regex("""(?<!\d)\d{1,2}[/.]\d{1,2}(?:[/.]\d{2,4})?(?!\d)""")
        private val QUALITY = Regex("""(?i)(?<![\p{L}\d])(?:4k|uhd|fhd|full hd|hd|sd|h\.?26[45]|hevc|60fps)(?![\p{L}\d])[²³]?""")
        private val BRACKETS = Regex("""[\[({][^\])}]*[\])}]""")
        private val SPLIT = Regex("""[|•·»►▶➤:;]|\s[-–—]+\s|\s[-–—]+$|^[-–—]+\s""")
        private val VERSUS = Regex("""\s+(?:x|vs?\.?|×|@)\s+""", RegexOption.IGNORE_CASE)
        private val TODAY = Regex("""\bjogos?\b.*\b(?:hoje|dia|agora|ao vivo|semana)\b|\bfutebol\b.*\b(?:hoje|dia|ao vivo)\b|^jogos$""")

        /** "Jogos do Dia", "⚽ JOGOS DE HOJE", "Futebol ao vivo hoje"; else a group for events. */
        fun isGroup(group: String?): Boolean {
            if (group == null) return false
            val name = group.lowercase().replace(Regex("""[^\p{L}\d]+"""), " ").trim()
            return TODAY.containsMatchIn(name)
        }

        fun parse(channel: String): MatchName {
            val time = TIME.findAll(channel).firstOrNull()
            val minute = time?.let { it.groupValues[1].toInt() * 60 + (it.groupValues[2].toIntOrNull() ?: 0) }
            var rest = channel
            time?.let { rest = rest.replaceRange(it.range, "|") }
            rest = rest.replace(DATE, "|").replace(QUALITY, "|").replace(BRACKETS, "|")
            val parts = rest.split(SPLIT).map { it.trim(' ', '-', '–', '—', '.', ',', '/', '#') }.filter { p -> p.any(Char::isLetter) }
            val match = parts.firstOrNull { VERSUS.containsMatchIn(it) }
            val sides = match?.split(VERSUS, limit = 2)?.map { it.trim() }?.takeIf { s -> s.size == 2 && s.all { it.any(Char::isLetter) } }
            return MatchName(sides?.get(0), sides?.get(1), minute, sides?.joinToString(" x ") ?: parts.maxByOrNull { it.length } ?: channel.trim())
        }
    }
}
