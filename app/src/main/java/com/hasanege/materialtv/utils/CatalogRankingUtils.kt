package com.hasanege.materialtv.utils

import com.hasanege.materialtv.model.Category
import com.hasanege.materialtv.model.LiveStream
import com.hasanege.materialtv.model.SeriesItem
import com.hasanege.materialtv.model.VodItem
import java.text.Normalizer
import java.util.Locale

/**
 * Regras de classificação e organização do catálogo STARLINK IPTV:
 * 1. Conteúdo adulto/+18/pornô fica sempre nas últimas posições por padrão (TV ao Vivo, Filmes e Séries).
 * 2. Categorias e recomendações são ordenadas por relevância, popularidade e histórico assistido,
 *    nunca por ordem alfabética A-Z.
 */
object CatalogRankingUtils {

    private val diacriticsRegex = Regex("\\p{InCombiningDiacriticalMarks}+")
    private val yearRegex = Regex("(19\\d{2}|20\\d{2})")

    // Termos inequívocos de conteúdo adulto / pornô (após normalização sem acento e minúscula)
    private val adultDirectSubstrings = listOf(
        "+18",
        "18+",
        "xxx",
        "porno",
        "porn",
        "adulto",
        "adultos",
        "erotico",
        "eroticos",
        "erotica",
        "eroticas",
        "playboy",
        "sextreme",
        "brazzers",
        "sex prive",
        "sexprive",
        "sexy hot",
        "sexyhot",
        "xvideos",
        "redtube",
        "pornhub",
        "onlyfans",
        "hentai",
        "proibidao",
        "proibido para menores",
        "canais hot",
        "canal hot",
        "venus tv",
        "hot tv",
        "prive tv",
        "canal prive",
        "canais prive",
        "filmes +18",
        "series +18",
        "canais +18"
    )

    private val adultTokenRegex = Regex("(^|[^a-z0-9])(adult|adults|sexy|prive|venus|hot|nsfw)([^a-z0-9]|$)")

    private val adultSafeExceptions = listOf(
        "adult swim",
        "hot wheels",
        "hotel",
        "hot fuzz",
        "hot tub",
        "red hot",
        "super hot",
        "venus williams",
        "planeta venus",
        "planet venus"
    )

    fun normalize(text: String?): String {
        if (text.isNullOrBlank()) return ""
        val decomposed = Normalizer.normalize(text, Normalizer.Form.NFD)
        return diacriticsRegex.replace(decomposed, "").lowercase(Locale.ROOT).trim()
    }

    fun isAdultText(text: String?): Boolean {
        val norm = normalize(text)
        if (norm.isEmpty()) return false
        if (adultSafeExceptions.any { norm.contains(it) }) return false
        if (adultDirectSubstrings.any { norm.contains(it) }) return true
        if (adultTokenRegex.containsMatchIn(norm)) return true
        return false
    }

    fun isAdultCategory(category: Category?): Boolean {
        return isAdultText(category?.categoryName)
    }

    /**
     * Calcula a relevância padrão de uma categoria para cada aba:
     * tab 0 = Filmes, tab 1 = Séries, tab 2 = TV ao Vivo.
     */
    fun categoryPopularityScore(categoryName: String?, tab: Int): Int {
        val norm = normalize(categoryName)
        if (norm.isEmpty()) return 0
        if (isAdultText(norm)) return -10_000

        var score = 0
        when (tab) {
            0 -> { // Filmes
                if (containsAny(norm, "lancamento", "em alta", "populares", "mais assistid", "destaque", "top ", "cinema", "2026", "2025")) score += 500
                if (containsAny(norm, "netflix", "prime", "amazon", "disney", "max", "hbo", "apple", "paramount", "globoplay", "star+", "telecine")) score += 350
                if (containsAny(norm, "acao", "aventura", "ficcao", "comedia", "suspense", "terror", "animacao", "infantil", "familia", "drama", "marvel", "dc", "heroi")) score += 220
                if (containsAny(norm, "nacional", "brasil", "2024", "4k", "uhd", "dublado", "classico", "documentario")) score += 120
                if (containsAny(norm, "outros", "diversos", "coletanea")) score -= 40
            }
            1 -> { // Séries
                if (containsAny(norm, "lancamento", "em alta", "populares", "mais assistid", "destaque", "top ", "2026", "2025")) score += 500
                if (containsAny(norm, "netflix", "max", "hbo", "prime", "amazon", "disney", "apple", "paramount", "globoplay", "star+")) score += 380
                if (containsAny(norm, "acao", "drama", "comedia", "ficcao", "suspense", "crime", "policial", "novela", "dorama", "k-drama", "anime", "infantil")) score += 240
                if (containsAny(norm, "nacional", "brasil", "minisserie", "mini serie", "documentario", "reality", "turca", "2024")) score += 120
                if (containsAny(norm, "outros", "diversos")) score -= 40
            }
            else -> { // TV ao Vivo
                if (containsAny(norm, "abertos", "aberto", "globo", "esporte", "sport", "futebol", "premiere", "ppv", "jogos", "campeonato")) score += 500
                if (containsAny(norm, "filmes", "series", "telecine", "hbo", "cinema", "variedades")) score += 380
                if (containsAny(norm, "noticia", "jornal", "infantil", "desenho", "kids", "documentario", "discovery", "animal")) score += 260
                if (containsAny(norm, "24h", "24 horas", "musica", "religioso", "4k", "uhd", "fhd")) score += 150
                if (containsAny(norm, "outros", "diversos", "radio")) score -= 40
            }
        }
        return score
    }

    /**
     * Ordena categorias respeitando:
     * 1. Ordem personalizada salva pelo usuário (se existir para ambas).
     * 2. Conteúdo adulto SEMPRE nas últimas posições por padrão.
     * 3. Categorias com itens assistidos pelo usuário primeiro.
     * 4. Score de popularidade/relevância da categoria + quantidade de itens (não A-Z).
     */
    fun <T> sortCategoryEntries(
        entries: List<Map.Entry<Category, List<T>>>,
        tab: Int,
        customOrder: List<String> = emptyList(),
        watchedCategoryIds: Set<String> = emptySet()
    ): List<Map.Entry<Category, List<T>>> {
        val orderMap = customOrder.withIndex().associate { it.value to it.index }
        return entries.sortedWith { a, b ->
            compareCategories(
                catA = a.key,
                catB = b.key,
                tab = tab,
                orderMap = orderMap,
                watchedCategoryIds = watchedCategoryIds,
                countA = a.value.size,
                countB = b.value.size
            )
        }
    }

    fun sortCategories(
        categories: List<Category>,
        tab: Int,
        customOrder: List<String> = emptyList(),
        watchedCategoryIds: Set<String> = emptySet()
    ): List<Category> {
        val orderMap = customOrder.withIndex().associate { it.value to it.index }
        return categories.sortedWith { a, b ->
            compareCategories(
                catA = a,
                catB = b,
                tab = tab,
                orderMap = orderMap,
                watchedCategoryIds = watchedCategoryIds,
                countA = 0,
                countB = 0
            )
        }
    }

    private fun compareCategories(
        catA: Category,
        catB: Category,
        tab: Int,
        orderMap: Map<String, Int>,
        watchedCategoryIds: Set<String>,
        countA: Int,
        countB: Int
    ): Int {
        val idA = catA.categoryId ?: ""
        val idB = catB.categoryId ?: ""
        val posA = orderMap[idA]
        val posB = orderMap[idB]

        if (posA != null && posB != null) return posA.compareTo(posB)
        if (posA != null) return -1
        if (posB != null) return 1

        // Regra absoluta no padrão inicial: conteúdo adulto SEMPRE por último
        val adultA = isAdultCategory(catA)
        val adultB = isAdultCategory(catB)
        if (adultA != adultB) return if (adultA) 1 else -1

        // Categorias que o usuário já assiste sobem naturalmente
        val watchedA = watchedCategoryIds.contains(idA)
        val watchedB = watchedCategoryIds.contains(idB)
        if (watchedA != watchedB) return if (watchedA) -1 else 1

        val scoreA = categoryPopularityScore(catA.categoryName, tab)
        val scoreB = categoryPopularityScore(catB.categoryName, tab)
        if (scoreA != scoreB) return scoreB.compareTo(scoreA)

        // Desempate por volume do catálogo (categorias principais têm mais títulos)
        if (countA != countB) return countB.compareTo(countA)

        return (catA.categoryName ?: "").compareTo(catB.categoryName ?: "", ignoreCase = true)
    }

    /**
     * Ordena filmes por popularidade/relevância (histórico + nota + ano/novidade + capa),
     * jogando itens adultos para o final.
     */
    fun rankMovies(
        movies: List<VodItem>,
        watchedIds: Set<Int> = emptySet()
    ): List<VodItem> {
        return movies.sortedByDescending { movie -> moviePopularityScore(movie, watchedIds) }
    }

    fun moviePopularityScore(movie: VodItem, watchedIds: Set<Int> = emptySet()): Double {
        if (isAdultText(movie.name)) return -100_000.0

        var score = 0.0
        val id = movie.streamId ?: 0
        if (id != 0 && watchedIds.contains(id)) score += 600.0

        val rating5 = (movie.rating5Based ?: 0.0).coerceIn(0.0, 5.0)
        score += rating5 * 110.0

        val year = extractYear(movie.year, movie.name)
        score += yearRecencyBonus(year)

        if (!movie.streamIcon.isNullOrBlank()) score += 40.0

        // IDs mais altos no Xtream geralmente correspondem a adições mais recentes
        if (id > 0) score += (id.toDouble() / 100_000.0).coerceAtMost(35.0)
        return score
    }

    /**
     * Ordena séries por popularidade/relevância (histórico + nota + atualização recente + capa),
     * jogando itens adultos para o final.
     */
    fun rankSeries(
        series: List<SeriesItem>,
        watchedIds: Set<Int> = emptySet()
    ): List<SeriesItem> {
        return series.sortedByDescending { item -> seriesPopularityScore(item, watchedIds) }
    }

    fun seriesPopularityScore(item: SeriesItem, watchedIds: Set<Int> = emptySet()): Double {
        if (isAdultText(item.name) || isAdultText(item.genre)) return -100_000.0

        var score = 0.0
        val id = item.seriesId ?: 0
        if (id != 0 && watchedIds.contains(id)) score += 600.0

        val rating5 = (item.rating5Based ?: 0.0).coerceIn(0.0, 5.0)
        val rating10 = (item.rating?.replace(",", ".")?.toDoubleOrNull() ?: 0.0).coerceIn(0.0, 10.0)
        val effectiveRating = maxOf(rating5 * 110.0, rating10 * 55.0)
        score += effectiveRating

        val year = extractYear(item.year ?: item.releaseDate, item.name)
        score += yearRecencyBonus(year)

        val lastMod = item.lastModified?.toLongOrNull() ?: 0L
        if (lastMod > 1_500_000_000L) {
            // Normaliza timestamp Unix recente (2020..2027) em 0..80 pontos
            score += ((lastMod - 1_500_000_000L).toDouble() / 3_500_000.0).coerceIn(0.0, 80.0)
        }

        if (!item.cover.isNullOrBlank()) score += 40.0
        if (!item.plot.isNullOrBlank()) score += 15.0
        if (id > 0) score += (id.toDouble() / 100_000.0).coerceAtMost(35.0)
        return score
    }

    /**
     * Ordena canais ao vivo por histórico assistido + canais mais conhecidos/populares no Brasil,
     * jogando canais adultos para o final.
     */
    fun rankLiveStreams(
        streams: List<LiveStream>,
        watchedIds: Set<Int> = emptySet()
    ): List<LiveStream> {
        return streams.sortedByDescending { stream -> livePopularityScore(stream, watchedIds) }
    }

    fun livePopularityScore(stream: LiveStream, watchedIds: Set<Int> = emptySet()): Double {
        val norm = normalize(stream.name)
        if (isAdultText(norm)) return -100_000.0

        var score = 0.0
        val id = stream.streamId ?: 0
        if (id != 0 && watchedIds.contains(id)) score += 1_200.0

        score += when {
            containsAny(norm, "globo", "sportv", "espn", "premiere", "sbt", "record", "cazetv", "caze tv") -> 600.0
            norm.startsWith("band ") || norm == "band" || containsAny(norm, "band hd", "band fhd", "band sp", "band rj", "bandsports") -> 560.0
            containsAny(norm, "telecine", "hbo", "tnt", "combate", "megapix", "warner", "universal", "star channel", "axn", "space", "cinemax") -> 480.0
            containsAny(norm, "discovery", "animal planet", "national geographic", "natgeo", "history", "a&e", "multishow", "gnt", "viva", "globonews", "cnn", "jovem pan", "bandnews", "record news") -> 360.0
            containsAny(norm, "cartoon", "disney", "nickelodeon", "gloob", "boomerang", "mtv", "bis", "nosso futebol", "paramount", "amc", "sony", "tlc", "home & health", "food network", "cultura", "redetv", "rede tv") -> 260.0
            else -> 0.0
        }

        if (!stream.streamIcon.isNullOrBlank()) score += 30.0
        if (!stream.epgChannelId.isNullOrBlank()) score += 20.0
        if (containsAny(norm, "4k", "uhd", "fhd")) score += 10.0

        return score
    }

    private fun extractYear(explicitYear: String?, title: String?): Int {
        explicitYear?.let { str ->
            yearRegex.find(str)?.value?.toIntOrNull()?.let { return it }
        }
        title?.let { str ->
            val matches = yearRegex.findAll(str).toList()
            matches.lastOrNull()?.value?.toIntOrNull()?.let { return it }
        }
        return 0
    }

    private fun yearRecencyBonus(year: Int): Double {
        return when {
            year >= 2026 -> 260.0
            year == 2025 -> 240.0
            year == 2024 -> 200.0
            year == 2023 -> 160.0
            year in 2020..2022 -> 120.0
            year in 2015..2019 -> 70.0
            year in 2000..2014 -> 35.0
            else -> 0.0
        }
    }

    private fun containsAny(text: String, vararg keywords: String): Boolean {
        return keywords.any { text.contains(it) }
    }
}
