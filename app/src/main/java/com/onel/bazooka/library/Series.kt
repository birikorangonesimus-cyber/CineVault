package com.onel.bazooka.library

/** One episode of a show, found from the file name. */
data class Episode(val video: Video, val season: Int, val episode: Int)

/** A show: all the episodes we found for it, across seasons. */
data class Series(val name: String, val episodes: List<Episode>, val recentRank: Int = 0) {
    val key: String get() = name.lowercase()
    val seasons: List<Int> get() = episodes.map { it.season }.distinct().sorted()
    fun episodesOf(season: Int): List<Episode> = episodes.filter { it.season == season }.sortedBy { it.episode }
    val ordered: List<Episode> get() = episodes.sortedWith(compareBy({ it.season }, { it.episode }))
}

/** The library split into shows and everything else. */
data class Grouped(val series: List<Series>, val movies: List<Video>)

private data class Parsed(val name: String, val season: Int, val episode: Int)

// "Show.Name.S02E05", "Show Name - 2x05", "Show Name Season 2 Episode 5"
private val patterns = listOf(
    Regex("""^(.*?)[\s._\-\[(]*[Ss](\d{1,2})[\s._\-]*[Ee](\d{1,3})(?!\d)"""),
    Regex("""^(.*?)[\s._\-]+(\d{1,2})[xX](\d{2,3})(?!\d)"""),
    Regex("""^(.*?)[\s._\-]*[Ss]eason[\s._\-]*(\d{1,2})[\s._\-]*(?:[Ee]pisode|[Ee]p|[Ee])[\s._\-]*(\d{1,3})(?!\d)""", RegexOption.IGNORE_CASE),
)

private fun cleanName(raw: String): String =
    raw.replace('.', ' ').replace('_', ' ')
        .replace(Regex("""[\[(]?\b(19|20)\d{2}\b[\])]?\s*$"""), "")     // a trailing year, e.g. "(2019)"
        .trim(' ', '-', '[', '(', ']', ')')
        .replace(Regex("\\s+"), " ")

private fun parse(title: String): Parsed? {
    for (p in patterns) {
        val m = p.find(title) ?: continue
        val name = cleanName(m.groupValues[1])
        if (name.isEmpty()) continue         // "S01E01.mkv" has no show name to group by
        return Parsed(name, m.groupValues[2].toInt(), m.groupValues[3].toInt())
    }
    return null
}

/** Groups files that look like episodes into shows; everything else stays a movie. */
fun groupSeries(videos: List<Video>): Grouped {
    val byShow = LinkedHashMap<String, MutableList<Episode>>()
    val names = HashMap<String, String>()
    val movies = mutableListOf<Video>()
    val firstSeen = HashMap<String, Int>()      // the list is newest first, so a low number means recently added
    for ((index, v) in videos.withIndex()) {
        val p = parse(v.title)
        if (p == null) { movies += v; continue }
        val key = p.name.lowercase()
        names.getOrPut(key) { p.name }
        firstSeen.getOrPut(key) { index }
        byShow.getOrPut(key) { mutableListOf() } += Episode(v, p.season, p.episode)
    }
    val series = byShow.map { (key, eps) -> Series(names.getValue(key), eps, firstSeen.getValue(key)) }
    return Grouped(series, movies)
}
