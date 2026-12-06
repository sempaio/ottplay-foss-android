package play.ott.nativeapp.ui

import play.ott.nativeapp.core.MediaEntry
import play.ott.nativeapp.core.MediaKind
import play.ott.nativeapp.core.XtreamGroup
import java.util.Locale

/**
 * Classificação ultra-rápida (sem Normalizer/Regex pesados por item) por popularidade,
 * mais vistos e famosos para o EveryCine:
 * - Conteúdo adulto/+18/pornô fica SEMPRE nas últimas posições em Filmes, Séries e TV ao Vivo.
 * - Categorias e itens são ordenados por relevância/popularidade e histórico assistido (nunca A–Z).
 */
internal object EveryCineCatalogRanking {

    private val adultDirectSubstrings = arrayOf(
        "+18", "18+", "xxx", "porno", "porn", "adulto", "adultos",
        "erotico", "eroticos", "erotica", "eroticas", "playboy",
        "sextreme", "brazzers", "sex prive", "sexprive", "sexy hot",
        "sexyhot", "xvideos", "redtube", "pornhub", "onlyfans", "hentai",
        "proibidao", "proibido para menores", "canais hot", "canal hot",
        "venus tv", "hot tv", "prive tv", "canal prive", "canais prive",
    )

    private val adultTokenWords = arrayOf("adult", "adults", "sexy", "prive", "venus", "hot", "nsfw")

    private val adultSafeExceptions = arrayOf(
        "adult swim", "hot wheels", "hotel", "hot fuzz", "hot tub",
        "red hot", "super hot", "venus williams", "planeta venus", "planet venus",
    )

    /** Fast ASCII-folding lowercase sem alocar Normalizer nem Regex. */
    fun normalize(text: String?): String {
        if (text.isNullOrBlank()) return ""
        val sb = StringBuilder(text.length)
        for (ch in text) {
            val c = ch.lowercaseChar()
            sb.append(
                when (c) {
                    'á', 'à', 'â', 'ã', 'ä' -> 'a'
                    'é', 'è', 'ê', 'ë' -> 'e'
                    'í', 'ì', 'î', 'ï' -> 'i'
                    'ó', 'ò', 'ô', 'õ', 'ö' -> 'o'
                    'ú', 'ù', 'û', 'ü' -> 'u'
                    'ç' -> 'c'
                    'ñ' -> 'n'
                    else -> c
                }
            )
        }
        return sb.toString().trim()
    }

    fun isAdultText(text: String?): Boolean {
        val norm = normalize(text)
        if (norm.isEmpty()) return false
        for (ex in adultSafeExceptions) {
            if (norm.contains(ex)) return false
        }
        for (sub in adultDirectSubstrings) {
            if (norm.contains(sub)) return true
        }
        for (word in adultTokenWords) {
            if (containsWholeWord(norm, word)) return true
        }
        return false
    }

    private fun containsWholeWord(text: String, word: String): Boolean {
        var idx = text.indexOf(word)
        while (idx >= 0) {
            val leftOk = idx == 0 || !text[idx - 1].isLetterOrDigit()
            val end = idx + word.length
            val rightOk = end >= text.length || !text[end].isLetterOrDigit()
            if (leftOk && rightOk) return true
            idx = text.indexOf(word, idx + 1)
        }
        return false
    }

    fun categoryPopularityScore(name: String, kind: MediaKind): Int {
        val norm = normalize(name)
        if (norm.isEmpty()) return 0
        if (isAdultText(norm)) return -100_000

        var score = 0
        when (kind) {
            MediaKind.MOVIE -> {
                if (hasAny(norm, "lancamento", "em alta", "populares", "mais assistid", "destaque", "oscar", "cinema", "top ", "2026", "2025")) score += 600
                if (hasAny(norm, "netflix", "prime", "amazon", "disney", "max", "hbo", "apple", "paramount", "globoplay", "star+", "telecine")) score += 420
                if (hasAny(norm, "acao", "aventura", "ficcao", "comedia", "suspense", "terror", "animacao", "infantil", "familia", "drama", "marvel", "dc", "heroi")) score += 260
                if (hasAny(norm, "nacional", "brasil", "2024", "4k", "uhd", "dublado", "classico", "documentario")) score += 140
                if (hasAny(norm, "outros", "diversos", "coletanea")) score -= 40
            }
            MediaKind.SERIES, MediaKind.EPISODE -> {
                if (hasAny(norm, "lancamento", "em alta", "populares", "mais assistid", "destaque", "top ", "2026", "2025")) score += 600
                if (hasAny(norm, "netflix", "max", "hbo", "prime", "amazon", "disney", "globoplay", "paramount", "apple", "star+")) score += 450
                if (hasAny(norm, "acao", "drama", "comedia", "ficcao", "suspense", "crime", "policial", "novela", "dorama", "k-drama", "anime", "infantil")) score += 260
                if (hasAny(norm, "nacional", "brasil", "minisserie", "documentario", "reality", "turca", "2024")) score += 140
                if (hasAny(norm, "amc", "brasil paralelo", "outros", "diversos")) score -= 60
            }
            MediaKind.LIVE -> {
                if (hasAny(norm, "globo", "abertos", "aberto", "esporte", "sport", "futebol", "premiere", "ppv", "espn", "sportv", "jogos")) score += 600
                if (hasAny(norm, "filmes", "series", "telecine", "hbo", "cinema", "variedades")) score += 440
                if (hasAny(norm, "noticia", "jornal", "infantil", "desenho", "kids", "documentario", "discovery", "animal")) score += 300
                if (hasAny(norm, "band", "sbt", "record", "24h", "musica", "religioso", "4k", "uhd", "fhd")) score += 180
                if (hasAny(norm, "cine sky", "radio", "outros", "diversos")) score -= 50
            }
        }
        return score
    }

    fun rankXtreamGroups(
        groups: List<XtreamGroup>,
        kind: MediaKind,
        watchedGroupNames: Set<String> = emptySet(),
    ): List<XtreamGroup> {
        if (groups.size <= 1) return groups
        val watchedNorm = watchedGroupNames.mapTo(HashSet()) { normalize(it) }
        val scored = groups.map { g ->
            val adult = isAdultText(g.name)
            val watched = normalize(g.name) in watchedNorm
            val score = if (adult) -100_000 else categoryPopularityScore(g.name, kind)
            Triple(g, (if (adult) -1_000_000 else 0) + (if (watched) 10_000 else 0) + score, g.name)
        }
        return scored.sortedWith(compareByDescending<Triple<XtreamGroup, Int, String>> { it.second }.thenBy { it.third.lowercase(Locale.ROOT) })
            .map { it.first }
    }

    fun rankEntries(
        entries: List<MediaEntry>,
        kind: MediaKind,
        watchedIds: Set<String> = emptySet(),
    ): List<MediaEntry> {
        if (entries.size <= 1) return entries
        return entries.sortedByDescending { entryScore(it, kind, watchedIds) }
    }

    fun entryScore(entry: MediaEntry, kind: MediaKind, watchedIds: Set<String> = emptySet()): Double {
        if (isAdultText(entry.name) || isAdultText(entry.group)) return -100_000.0
        var score = 0.0
        if (entry.id in watchedIds) score += 1_200.0

        if (kind == MediaKind.LIVE) {
            val norm = normalize(entry.name)
            score += when {
                hasAny(norm, "globo", "sportv", "espn", "premiere", "sbt", "record", "cazetv", "caze tv") -> 650.0
                norm.startsWith("band ") || norm == "band" || hasAny(norm, "band sp", "band rj", "band hd", "band fhd", "bandsports") -> 580.0
                hasAny(norm, "telecine", "hbo", "tnt", "combate", "megapix", "warner", "universal", "star channel", "axn", "space", "cinemax") -> 500.0
                hasAny(norm, "discovery", "animal planet", "national geographic", "natgeo", "history", "a&e", "multishow", "gnt", "viva", "globonews", "cnn", "jovem pan", "bandnews", "record news") -> 380.0
                hasAny(norm, "cartoon", "disney", "nickelodeon", "gloob", "boomerang", "mtv", "bis", "nosso futebol", "paramount", "amc", "sony", "tlc", "home & health", "food network", "cultura", "redetv", "rede tv") -> 260.0
                else -> 0.0
            }
            if (entry.logo.isNotBlank()) score += 40.0
            if (hasAny(norm, "fhd", "4k", "uhd")) score += 15.0
        } else {
            val year = extractRecentYearFast(entry.name)
            score += when {
                year >= 2026 -> 300.0
                year == 2025 -> 260.0
                year == 2024 -> 220.0
                year == 2023 -> 170.0
                year in 2020..2022 -> 120.0
                year in 2015..2019 -> 60.0
                else -> 0.0
            }
            if (entry.logo.isNotBlank()) score += 50.0
            if (entry.description.isNotBlank()) score += 20.0
        }
        return score
    }

    /** Extrai ano 19xx/20xx sem Regex (zero alocação). */
    private fun extractRecentYearFast(text: String): Int {
        val len = text.length
        if (len < 4) return 0
        for (i in len - 4 downTo 0) {
            val c0 = text[i]
            val c1 = text[i + 1]
            if ((c0 == '2' && c1 == '0') || (c0 == '1' && c1 == '9')) {
                val c2 = text[i + 2]
                val c3 = text[i + 3]
                if (c2 in '0'..'9' && c3 in '0'..'9') {
                    return (c0 - '0') * 1000 + (c1 - '0') * 100 + (c2 - '0') * 10 + (c3 - '0')
                }
            }
        }
        return 0
    }

    private fun hasAny(text: String, vararg keywords: String): Boolean {
        for (kw in keywords) {
            if (text.contains(kw)) return true
        }
        return false
    }
}
