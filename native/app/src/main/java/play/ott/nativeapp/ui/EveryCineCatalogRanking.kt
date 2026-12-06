package play.ott.nativeapp.ui

import play.ott.nativeapp.core.MediaEntry
import play.ott.nativeapp.core.MediaKind
import play.ott.nativeapp.core.XtreamGroup
import java.text.Normalizer
import java.util.Locale

/**
 * Classificação por popularidade, mais vistos e famosos para o EveryCine:
 * - Conteúdo adulto/+18/pornô fica SEMPRE nas últimas posições em Filmes, Séries e TV ao Vivo.
 * - Categorias e itens são ordenados por relevância/popularidade e histórico assistido (nunca A–Z).
 */
internal object EveryCineCatalogRanking {

    private val diacriticsRegex = Regex("\\p{InCombiningDiacriticalMarks}+")
    private val yearRegex = Regex("(19\\d{2}|20\\d{2})")

    private val adultDirectSubstrings = listOf(
        "+18", "18+", "xxx", "porno", "porn", "adulto", "adultos",
        "erotico", "eroticos", "erotica", "eroticas", "playboy",
        "sextreme", "brazzers", "sex prive", "sexprive", "sexy hot",
        "sexyhot", "xvideos", "redtube", "pornhub", "onlyfans", "hentai",
        "proibidao", "proibido para menores", "canais hot", "canal hot",
        "venus tv", "hot tv", "prive tv", "canal prive", "canais prive",
    )

    private val adultTokenRegex = Regex("(^|[^a-z0-9])(adult|adults|sexy|prive|venus|hot|nsfw)([^a-z0-9]|$)")

    private val adultSafeExceptions = listOf(
        "adult swim", "hot wheels", "hotel", "hot fuzz", "hot tub",
        "red hot", "super hot", "venus williams", "planeta venus", "planet venus",
    )

    fun normalize(text: String?): String {
        if (text.isNullOrBlank()) return ""
        return diacriticsRegex.replace(Normalizer.normalize(text, Normalizer.Form.NFD), "")
            .lowercase(Locale.ROOT)
            .trim()
    }

    fun isAdultText(text: String?): Boolean {
        val norm = normalize(text)
        if (norm.isEmpty()) return false
        if (adultSafeExceptions.any { norm.contains(it) }) return false
        if (adultDirectSubstrings.any { norm.contains(it) }) return true
        return adultTokenRegex.containsMatchIn(norm)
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
        val watchedNorm = watchedGroupNames.map { normalize(it) }.toSet()
        return groups.sortedWith { a, b ->
            val adultA = isAdultText(a.name)
            val adultB = isAdultText(b.name)
            if (adultA != adultB) return@sortedWith if (adultA) 1 else -1

            val watchedA = normalize(a.name) in watchedNorm
            val watchedB = normalize(b.name) in watchedNorm
            if (watchedA != watchedB) return@sortedWith if (watchedA) -1 else 1

            val scoreA = categoryPopularityScore(a.name, kind)
            val scoreB = categoryPopularityScore(b.name, kind)
            if (scoreA != scoreB) return@sortedWith scoreB.compareTo(scoreA)

            a.name.compareTo(b.name, ignoreCase = true)
        }
    }

    fun rankEntries(
        entries: List<MediaEntry>,
        kind: MediaKind,
        watchedIds: Set<String> = emptySet(),
    ): List<MediaEntry> {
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
            val year = yearRegex.findAll(entry.name).lastOrNull()?.value?.toIntOrNull() ?: 0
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
            val numericId = entry.id.filter { it.isDigit() }.toLongOrNull() ?: 0L
            if (numericId > 0L) score += (numericId.toDouble() / 1_000_000.0).coerceAtMost(40.0)
        }
        return score
    }

    private fun hasAny(text: String, vararg keywords: String): Boolean = keywords.any { text.contains(it) }
}
