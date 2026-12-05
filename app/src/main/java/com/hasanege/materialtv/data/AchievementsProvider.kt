package com.hasanege.materialtv.data

import com.hasanege.materialtv.model.Achievement
import com.hasanege.materialtv.model.AchievementCategory
import com.hasanege.materialtv.model.AchievementRequirement

object AchievementsProvider {
    val ALL: List<Achievement> = listOf(
        // ── Tempo de Reprodução (10) ──
        Achievement(1,  "Primeiro Passo",     "Alcance 1 hora total assistida.",                      "🚀", AchievementCategory.WATCH_TIME, AchievementRequirement.WatchHours(1), 1),
        Achievement(2,  "Aquecendo",          "Alcance 5 horas totais assistidas.",                   "☕", AchievementCategory.WATCH_TIME, AchievementRequirement.WatchHours(5), 5),
        Achievement(3,  "Noite de Cinema",    "Alcance 10 horas totais assistidas.",                  "🌙", AchievementCategory.WATCH_TIME, AchievementRequirement.WatchHours(10), 10),
        Achievement(4,  "Fim de Semana",      "Alcance 25 horas totais assistidas.",                  "🎉", AchievementCategory.WATCH_TIME, AchievementRequirement.WatchHours(25), 25),
        Achievement(5,  "Maratonista",        "Alcance 50 horas totais assistidas.",                  "🏃", AchievementCategory.WATCH_TIME, AchievementRequirement.WatchHours(50), 50),
        Achievement(6,  "Espectador Fiel",    "Alcance 100 horas totais assistidas.",                 "⭐", AchievementCategory.WATCH_TIME, AchievementRequirement.WatchHours(100), 100),
        Achievement(7,  "Viciado em TV",      "Alcance 200 horas totais assistidas.",                 "📺", AchievementCategory.WATCH_TIME, AchievementRequirement.WatchHours(200), 200),
        Achievement(8,  "Tempo Lendário",     "Alcance 500 horas totais assistidas.",                 "💎", AchievementCategory.WATCH_TIME, AchievementRequirement.WatchHours(500), 500),
        Achievement(9,  "Jornada Épica",      "Alcance 1000 horas totais assistidas.",                "🏆", AchievementCategory.WATCH_TIME, AchievementRequirement.WatchHours(1000), 1000),
        Achievement(10, "Atemporal",          "Alcance 2000 horas totais assistidas.",                "👑", AchievementCategory.WATCH_TIME, AchievementRequirement.WatchHours(2000), 2000),

        // ── Quantidade de Conteúdo (10) ──
        Achievement(11, "Primeira Sessão",    "Assista a 1 conteúdo.",                                "🎯", AchievementCategory.CONTENT_COUNT, AchievementRequirement.ItemsWatched(1), 1),
        Achievement(12, "Olhos Curiosos",     "Assista a 10 conteúdos.",                              "👀", AchievementCategory.CONTENT_COUNT, AchievementRequirement.ItemsWatched(10), 10),
        Achievement(13, "Frequente",          "Assista a 25 conteúdos.",                              "📋", AchievementCategory.CONTENT_COUNT, AchievementRequirement.ItemsWatched(25), 25),
        Achievement(14, "Colecionador",       "Assista a 50 conteúdos.",                              "📚", AchievementCategory.CONTENT_COUNT, AchievementRequirement.ItemsWatched(50), 50),
        Achievement(15, "Cinéfilo",           "Assista a 100 conteúdos.",                             "🎬", AchievementCategory.CONTENT_COUNT, AchievementRequirement.ItemsWatched(100), 100),
        Achievement(16, "Catálogo Completo",  "Assista a 250 conteúdos.",                             "🗂️", AchievementCategory.CONTENT_COUNT, AchievementRequirement.ItemsWatched(250), 250),
        Achievement(17, "Coleção Lendária",   "Assista a 500 conteúdos.",                             "📦", AchievementCategory.CONTENT_COUNT, AchievementRequirement.ItemsWatched(500), 500),
        Achievement(18, "Sala de Cinema",     "Assista a 50 filmes.",                                 "🍿", AchievementCategory.CONTENT_COUNT, AchievementRequirement.MoviesWatched(50), 50),
        Achievement(19, "Arquivo de Séries",  "Assista a 50 séries.",                                 "📀", AchievementCategory.CONTENT_COUNT, AchievementRequirement.SeriesWatched(50), 50),
        Achievement(20, "Sempre ao Vivo",     "Assista a 50 canais ao vivo.",                         "📡", AchievementCategory.CONTENT_COUNT, AchievementRequirement.LiveWatched(50), 50),

        // ── Descoberta de Gêneros (6) ──
        Achievement(21, "Fã de Ficção",       "Assista a um título de ficção científica.",            "👾", AchievementCategory.GENRE, AchievementRequirement.Custom({ true }), 1),
        Achievement(22, "Mestre do Suspense", "Assista a um título de suspense.",                     "😱", AchievementCategory.GENRE, AchievementRequirement.Custom({ true }), 1),
        Achievement(23, "Hora da Comédia",    "Assista a um título de comédia.",                      "😂", AchievementCategory.GENRE, AchievementRequirement.Custom({ true }), 1),
        Achievement(24, "Herói de Ação",      "Assista a um título de ação.",                         "💥", AchievementCategory.GENRE, AchievementRequirement.Custom({ true }), 1),
        Achievement(25, "Documentarista",     "Assista a um documentário.",                           "🌍", AchievementCategory.GENRE, AchievementRequirement.Custom({ true }), 1),
        Achievement(26, "Alma Romântica",     "Assista a um título de romance.",                      "💕", AchievementCategory.GENRE, AchievementRequirement.Custom({ true }), 1),

        // ── Especiais (10) ──
        Achievement(27, "Até o Fim",          "Conclua 90% ou mais de 10 conteúdos.",                 "✅", AchievementCategory.SPECIAL, AchievementRequirement.CompletionRate(90), 10),
        Achievement(28, "Perfeccionista",     "Assista 100% de 10 conteúdos.",                        "🎯", AchievementCategory.SPECIAL, AchievementRequirement.CompletionRate(100), 10),
        Achievement(29, "Coruja Noturna",     "Assista durante a madrugada.",                         "🦉", AchievementCategory.SPECIAL, AchievementRequirement.Custom({ true }), 1),
        Achievement(30, "Fim de Semana VIP",  "Assista durante o fim de semana.",                     "🎪", AchievementCategory.SPECIAL, AchievementRequirement.Custom({ true }), 1),
        Achievement(31, "Maratona de Série",  "Assista a 3 episódios seguidos.",                      "🔗", AchievementCategory.SPECIAL, AchievementRequirement.Custom({ true }), 3),
        Achievement(32, "Mestre da Maratona", "Assista a 10 episódios seguidos.",                     "🔥", AchievementCategory.SPECIAL, AchievementRequirement.Custom({ true }), 10),
        Achievement(33, "Explorador",         "Assista a conteúdos de 5 categorias diferentes.",      "🧭", AchievementCategory.SPECIAL, AchievementRequirement.Custom({ true }), 5),
        Achievement(34, "Desbravador",        "Assista a conteúdos de 15 categorias diferentes.",     "🗺️", AchievementCategory.SPECIAL, AchievementRequirement.Custom({ true }), 15),
        Achievement(35, "Clássico Cult",      "Assista a um filme lançado antes de 1990.",            "🎞️", AchievementCategory.SPECIAL, AchievementRequirement.Custom({ true }), 1),
        Achievement(36, "Lançamento",         "Assista a um conteúdo lançado após 2024.",             "🆕", AchievementCategory.SPECIAL, AchievementRequirement.Custom({ true }), 1),

        // ── Engajamento (8) ──
        Achievement(37, "Caçador de Favoritos","Adicione 5 conteúdos aos favoritos.",                 "❤️", AchievementCategory.ENGAGEMENT, AchievementRequirement.Custom({ true }), 5),
        Achievement(38, "Super Favoritos",    "Adicione 15 conteúdos aos favoritos.",                 "💝", AchievementCategory.ENGAGEMENT, AchievementRequirement.Custom({ true }), 15),
        Achievement(39, "Avaliador",          "Avalie 5 conteúdos.",                                  "⭐", AchievementCategory.ENGAGEMENT, AchievementRequirement.Custom({ true }), 5),
        Achievement(40, "Crítico",            "Avalie 20 conteúdos.",                                 "📝", AchievementCategory.ENGAGEMENT, AchievementRequirement.Custom({ true }), 20),
        Achievement(41, "Primeiro Download",  "Faça seu primeiro download offline.",                  "⬇️", AchievementCategory.ENGAGEMENT, AchievementRequirement.Custom({ true }), 1),
        Achievement(42, "Acervo Offline",     "Baixe 10 conteúdos para assistir offline.",            "💾", AchievementCategory.ENGAGEMENT, AchievementRequirement.Custom({ true }), 10),
        Achievement(43, "Curador",            "Crie uma lista de favoritos.",                         "📁", AchievementCategory.ENGAGEMENT, AchievementRequirement.Custom({ true }), 1),
        Achievement(44, "Compartilhador",     "Compartilhe um conteúdo.",                             "📤", AchievementCategory.ENGAGEMENT, AchievementRequirement.Custom({ true }), 1),

        // ── Sequência (6) ──
        Achievement(45, "Primeira Semana",    "Assista por 7 dias consecutivos.",                     "📅", AchievementCategory.STREAK, AchievementRequirement.UniqueDays(7), 7),
        Achievement(46, "Duas Semanas",       "Assista por 14 dias consecutivos.",                    "📆", AchievementCategory.STREAK, AchievementRequirement.UniqueDays(14), 14),
        Achievement(47, "Um Mês",             "Assista por 30 dias consecutivos.",                    "🗓️", AchievementCategory.STREAK, AchievementRequirement.UniqueDays(30), 30),
        Achievement(48, "Dois Meses",         "Assista por 60 dias consecutivos.",                    "📊", AchievementCategory.STREAK, AchievementRequirement.UniqueDays(60), 60),
        Achievement(49, "Três Meses",         "Assista por 90 dias consecutivos.",                    "📈", AchievementCategory.STREAK, AchievementRequirement.UniqueDays(90), 90),
        Achievement(50, "Espectador do Ano",  "Assista por 365 dias consecutivos.",                   "🏅", AchievementCategory.STREAK, AchievementRequirement.UniqueDays(365), 365)
    )

    fun getById(id: Int): Achievement? = ALL.find { it.id == id }

    fun getByCategory(category: AchievementCategory): List<Achievement> = ALL.filter { it.category == category }
}
