package play.ott.nativeapp.ui

import play.ott.nativeapp.core.MediaEntry
import play.ott.nativeapp.core.MediaKind
import play.ott.nativeapp.core.XtreamGroup
import java.util.Locale

/**
 * Classificação ultra-rápida por mais assistidos pelo usuário, melhores canais e popularidade
 * (NUNCA por ordem alfabética A–Z) com conteúdo adulto/+18/pornô sempre por último.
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
        return isAdultNormalized(norm)
    }

    private fun isAdultNormalized(norm: String): Boolean {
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

    /**
     * Tiers distintos por popularidade (evita empates que cairiam em ordem alfabética A–Z).
     */
    fun categoryPopularityScore(name: String, kind: MediaKind): Int {
        val norm = normalize(name)
        if (norm.isEmpty()) return 0
        if (isAdultText(norm)) return -100_000

        return when (kind) {
            MediaKind.MOVIE -> when {
                hasAny(norm, "mais assistid", "em alta", "populares", "destaque", "top ") -> 950
                hasAny(norm, "lancamento", "2026", "2025") -> 900
                hasAny(norm, "cinema", "oscar") -> 840
                hasAny(norm, "4k", "uhd") -> 820
                hasAny(norm, "netflix") -> 780
                hasAny(norm, "max", "hbo") -> 740
                hasAny(norm, "disney") -> 710
                hasAny(norm, "prime", "amazon") -> 680
                hasAny(norm, "globoplay", "telecine") -> 640
                hasAny(norm, "paramount", "apple", "star+") -> 600
                hasAny(norm, "acao", "aventura", "heroi", "marvel", "dc") -> 540
                hasAny(norm, "comedia", "animacao", "infantil", "familia") -> 490
                hasAny(norm, "ficcao", "suspense", "terror", "drama", "fantasia", "crime", "dramas curtos") -> 440
                hasAny(norm, "nacional", "brasil", "2024", "dublado") -> 360
                hasAny(norm, "classico", "documentario", "romance", "guerra", "natalino") -> 240
                hasAny(norm, "legendado") -> 220
                hasAny(norm, "outros", "diversos", "coletanea") -> 50
                else -> 180
            }
            MediaKind.SERIES, MediaKind.EPISODE -> when {
                hasAny(norm, "mais assistid", "em alta", "populares", "destaque", "top ") -> 950
                hasAny(norm, "lancamento", "2026", "2025") -> 900
                hasAny(norm, "netflix") -> 840
                hasAny(norm, "max", "hbo") -> 790
                hasAny(norm, "disney") -> 750
                hasAny(norm, "globoplay") -> 710
                hasAny(norm, "prime", "amazon") -> 670
                hasAny(norm, "paramount", "star+") -> 620
                hasAny(norm, "apple") -> 580
                hasAny(norm, "novela", "dorama", "k-drama", "anime", "crunchyroll") -> 520
                hasAny(norm, "discovery plus") -> 480
                hasAny(norm, "acao", "drama", "comedia", "ficcao", "suspense", "crime", "policial") -> 460
                hasAny(norm, "turca") -> 440
                hasAny(norm, "lionsgate") -> 420
                hasAny(norm, "mexicana") -> 380
                hasAny(norm, "claro video") -> 360
                hasAny(norm, "infantil", "nacional", "brasil", "minisserie", "reality") -> 340
                hasAny(norm, "documentario", "2024") -> 260
                hasAny(norm, "outras produtoras", "amc", "brasil paralelo", "outros", "diversos") -> 90
                else -> 180
            }
            MediaKind.LIVE -> when {
                hasAny(norm, "tv aberta & fast", "tv aberta e fast", "pluto", "fast br", "canais abertos") -> 980
                hasAny(norm, "globo capitais", "globo sp", "globo rj") -> 960
                hasAny(norm, "globo") -> 910
                hasAny(norm, "esporte", "sport", "futebol", "premiere", "ppv", "espn", "sportv", "jogos") -> 860
                hasAny(norm, "abertos", "aberto") -> 810
                hasAny(norm, "filmes", "series", "telecine", "hbo", "cinema") -> 750
                hasAny(norm, "noticia", "jornal") -> 680
                hasAny(norm, "infantil", "desenho", "kids") -> 620
                hasAny(norm, "documentario", "discovery", "animal") -> 560
                hasAny(norm, "variedades", "entretenimento", "novela") -> 500
                hasAny(norm, "sbt", "record", "band") -> 440
                hasAny(norm, "24h", "musica", "religioso", "4k", "uhd", "fhd") -> 340
                hasAny(norm, "cine sky", "radio", "outros", "diversos") -> 90
                else -> 200
            }
        }
    }

    fun rankXtreamGroups(
        groups: List<XtreamGroup>,
        kind: MediaKind,
        watchedGroupNames: Set<String> = emptySet(),
        watchedGroupCounts: Map<String, Int> = emptyMap(),
    ): List<XtreamGroup> {
        if (groups.size <= 1) return groups
        val watchedNorm = watchedGroupNames.mapTo(HashSet()) { normalize(it) }
        val countNorm = HashMap<String, Int>(watchedGroupCounts.size)
        watchedGroupCounts.forEach { (k, v) ->
            val nk = normalize(k)
            if (nk.isNotEmpty()) countNorm[nk] = (countNorm[nk] ?: 0) + v
        }
        val scored = groups.map { g ->
            val norm = normalize(g.name)
            val adult = isAdultText(norm)
            val watchCount = countNorm[norm] ?: if (norm in watchedNorm) 1 else 0
            val pop = if (adult) -100_000 else categoryPopularityScore(g.name, kind)
            val total = (if (adult) -1_000_000 else 0) + (watchCount * 3_000) + pop
            Triple(g, total, deterministicMixScore(g.id))
        }
        return scored.sortedWith(
            compareByDescending<Triple<XtreamGroup, Int, Double>> { it.second }
                .thenByDescending { it.third }
        ).map { it.first }
    }

    private class ScoredEntry(val index: Int, val entry: MediaEntry, val score: Double)

    fun rankEntries(
        entries: List<MediaEntry>,
        kind: MediaKind,
        watchedIds: Set<String> = emptySet(),
        favoriteIds: Set<String> = emptySet(),
    ): List<MediaEntry> {
        val n = entries.size
        if (n <= 1) return entries
        val groupAdultCache = HashMap<String, Boolean>(32)
        val scores = DoubleArray(n)
        for (i in 0 until n) {
            val e = entries[i]
            val groupAdult = groupAdultCache.getOrPut(e.group) { isAdultText(e.group) }
            scores[i] = scoreEntryFast(e, kind, watchedIds, favoriteIds, groupAdult)
        }
        val indices = Array(n) { it }
        java.util.Arrays.sort(indices) { a, b ->
            val cmp = scores[b].compareTo(scores[a])
            if (cmp != 0) cmp else a.compareTo(b)
        }
        return List(n) { entries[indices[it]] }
    }

    fun rankTopEntries(
        entries: List<MediaEntry>,
        kind: MediaKind,
        limit: Int,
        watchedIds: Set<String> = emptySet(),
        favoriteIds: Set<String> = emptySet(),
    ): List<MediaEntry> {
        if (limit <= 0 || entries.isEmpty()) return emptyList()
        if (entries.size <= limit) return rankEntries(entries, kind, watchedIds, favoriteIds)

        val groupAdultCache = HashMap<String, Boolean>(32)
        val heap = java.util.PriorityQueue<ScoredEntry>(limit + 1) { a, b ->
            val cmp = a.score.compareTo(b.score)
            if (cmp != 0) cmp else b.index.compareTo(a.index)
        }

        for (i in entries.indices) {
            val e = entries[i]
            val groupAdult = groupAdultCache.getOrPut(e.group) { isAdultText(e.group) }
            val s = scoreEntryFast(e, kind, watchedIds, favoriteIds, groupAdult)
            val top = heap.peek()
            if (heap.size < limit) {
                heap.add(ScoredEntry(i, e, s))
            } else if (top != null && (s > top.score || (s == top.score && i < top.index))) {
                heap.poll()
                heap.add(ScoredEntry(i, e, s))
            }
        }

        return heap.sortedWith { a, b ->
            val cmp = b.score.compareTo(a.score)
            if (cmp != 0) cmp else a.index.compareTo(b.index)
        }.map { it.entry }
    }

    fun entryScore(
        entry: MediaEntry,
        kind: MediaKind,
        watchedIds: Set<String> = emptySet(),
        favoriteIds: Set<String> = emptySet(),
    ): Double = scoreEntryFast(
        entry = entry,
        kind = kind,
        watchedIds = watchedIds,
        favoriteIds = favoriteIds,
        groupIsAdult = isAdultText(entry.group),
    )

    private fun scoreEntryFast(
        entry: MediaEntry,
        kind: MediaKind,
        watchedIds: Set<String>,
        favoriteIds: Set<String>,
        groupIsAdult: Boolean,
    ): Double {
        if (groupIsAdult) return -100_000.0
        val norm = normalize(entry.name)
        if (isAdultNormalized(norm)) return -100_000.0

        var score = 0.0
        if (entry.id in watchedIds) score += 2_000.0
        if (entry.id in favoriteIds) score += 1_000.0

        if (kind == MediaKind.LIVE) {
            score += when {
                hasAny(norm, "globo sp", "globo rj", "tv globo") -> 820.0
                hasAny(norm, "globo") -> 760.0
                hasAny(norm, "sportv", "espn", "premiere", "cazetv", "caze tv") -> 730.0
                hasAny(norm, "sbt", "record") -> 670.0
                norm.startsWith("band ") || norm == "band" || hasAny(norm, "band sp", "band rj", "band hd", "band fhd", "bandsports") -> 640.0
                hasAny(norm, "telecine", "hbo", "tnt", "combate", "megapix", "warner", "universal", "star channel", "axn", "space", "cinemax") -> 560.0
                hasAny(norm, "discovery", "animal planet", "national geographic", "natgeo", "history", "a&e", "multishow", "gnt", "viva", "globonews", "cnn", "jovem pan", "bandnews", "record news") -> 440.0
                hasAny(norm, "cartoon", "disney", "nickelodeon", "gloob", "boomerang", "mtv", "bis", "nosso futebol", "paramount", "amc", "sony", "tlc", "home & health", "food network", "cultura", "redetv", "rede tv") -> 320.0
                else -> 0.0
            }
            if (StableStreamBadge.isStableDirectChannel(entry)) score += 350.0
            if (entry.logo.isNotBlank()) score += 45.0
            if (hasAny(norm, "fhd", "4k", "uhd")) score += 20.0
            score += deterministicMixScore(entry.id) * 0.75
        } else {
            if (hasAny(norm, "[cinema]", "cinema", "lancamento")) score += 260.0
            val year = extractRecentYearFast(entry.name)
            score += when {
                year >= 2026 -> 420.0
                year == 2025 -> 360.0
                year == 2024 -> 300.0
                year == 2023 -> 240.0
                year in 2020..2022 -> 160.0
                year in 2015..2019 -> 80.0
                else -> 0.0
            }
            if (hasAny(norm, "4k", "uhd", "hybrid")) score += 70.0
            if (hasAny(norm, "dublado", "dual")) score += 35.0
            if (entry.logo.isNotBlank()) score += 50.0
            if (entry.logo.contains("tmdb.org", ignoreCase = true)) score += 15.0
            if (entry.description.isNotBlank()) score += 25.0
            // Desempate determinístico não-alfabético (evita manter ordem A–Z do servidor)
            score += deterministicMixScore(entry.id)
        }
        return score
    }

    /** Mistura determinística estável (0.0..19.999) que quebra empates A–Z sem sobrepor tiers reais. */
    private fun deterministicMixScore(id: String): Double {
        var h = -0x7ee3623b928238b3L // FNV offset basis (64-bit)
        for (ch in id) {
            h = (h xor ch.code.toLong()) * 0x100000001b3L
        }
        // Murmur3 fmix64 finalizer
        h = h xor (h ushr 33)
        h *= -0xae502812aa7333L
        h = h xor (h ushr 33)
        h *= -0x3b314601e57a13adL
        h = h xor (h ushr 33)
        val positive = h and 0x7fff_ffff_ffff_ffffL
        return (positive % 20_000L) / 1_000.0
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
