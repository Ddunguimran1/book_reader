package com.bookreader.app.library

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.bookreader.app.R
import com.bookreader.app.data.Book

/** Stored by name, so names must not change. [words] are looked for, in order, in the title, the author and the subjects the file names. */
enum class Genre(val label: Int, words: String) {
    CRIME(R.string.genre_crime, "murder|serial killer|psychopath|mindhunter|fights monsters|without conscience|anatomy of evil|american predator|true crime|criminal|detective|forensic|gift of fear|dahmer|mafia"),
    MONEY(R.string.genre_money, "money|rich|investor|investing|invest|die with zero|wealth|finance|financial|millionaire|munger|almanack|business|economics|economy|startup|entrepreneur|marketing|stocks|budget"),
    FOCUS(R.string.genre_focus, "deep work|getting things done|make time|eat that frog|essentialism|time block|not to do list|four thousand weeks|productivity|procrastinat|7 habits|atomic habits|habit|discipline|focus|time management|planner"),
    FAITH(R.string.genre_faith, "prayer|prayers|pious|quran|qur an|bible|islam|muslim|christian|god|ghazzali|ghazali|yasmin mogahed|reclaim your heart|four agreements|dispenza|spiritual|religion|religious|faith|soul|buddha|buddhism|meditation"),
    INFLUENCE(R.string.genre_influence, "48 laws|laws of human nature|seduction|seductions|the prince|art of war|influence|pre suasion|persuasion psychology|win friends|negotiat|split the difference|crucial conversations|nonviolent communication|body language|manipulat|in sheeps clothing|surrounded by|penetrating the secret society|robert greene|cialdini|leadership|power"),
    PSYCHOLOGY(R.string.genre_psychology, "psycholog|thinking fast|predictably irrational|emotional intelligence|mindset|body keeps the score|trauma|attached|resilience|brain|mind|behavior|behaviour|therapy|anxiety|depression|kahneman|ariely|personality"),
    IDEAS(R.string.genre_ideas, "thinking in|thinking clearly|how to solve|range|philosoph|stoic|meditations|nietzsche|plato|aristotle|logic|systems|decision|wisdom|man s search|mans search|courage to be disliked|courage of being disliked|ideas|essays|walden"),
    GROWTH(R.string.genre_growth, "self help|self improvement|happiness|the mountain is you|confidence|motivation|purpose|women|men|relationships|love|life"),
    HISTORY(R.string.genre_history, "history|sapiens|factfulness|harari|civilization|empire|war|revolution|ancient|politics|society|biography|autobiography|memoir"),
    SCIENCE(R.string.genre_science, "science|physics|biology|chemistry|mathematics|universe|cosmos|evolution|nature|medicine|medical|health"),
    TECH(R.string.genre_tech, "programming|software|computer|coding|python|java|javascript|php|linux|windows|network|networks|security|hacking|cyber|algorithms|database|engineering"),
    FICTION(R.string.genre_fiction, "fiction|novel|dracula|frankenstein|moby dick|pride and prejudice|alice s adventures|wonderland|emma|austen|dickens|melville|stoker|carroll|shelley|tolstoy|dostoevsky|fantasy|romance|thriller|adventure|poetry|poems|stories|tales"),
    ;

    /** Whole words, except that a word may go on past its end ("psycholog", "negotiat"). */
    val pattern = Regex("\\b(?:${words.split('|').joinToString("|") { if (it.length > 6 || ' ' in it) it else "$it\\b" }})")
}

private fun plain(text: String) = fold(text).replace(Regex("[^\\p{L}\\p{N}]+"), " ")

/** A guess from the book's own words. The name of a book says more than its author, and both say more than the file's subjects. */
fun guessGenre(title: String, author: String?, subjects: String?): Genre? =
    listOfNotNull(title, author, subjects).firstNotNullOfOrNull { text -> plain(text).let { words -> Genre.entries.firstOrNull { it.pattern.containsMatchIn(words) } } }

/** The shelf a book stands on: the one the reader chose, or our guess, or null while neither is known. */
val Book.shelf: String? get() = genre ?: guessGenre(title, author, subjects)?.name

/** Shelves with the most books first; books nobody has placed yet come last, under null. */
fun List<Book>.shelves(): List<Pair<String?, List<Book>>> =
    groupBy { it.shelf }.toList().sortedWith(compareBy<Pair<String?, List<Book>>> { it.first == null }.thenByDescending { it.second.size }.thenBy { it.first })
        .map { (shelf, books) -> shelf to books.forCarousel() }

/** One of ours in the reader's language, or the name they typed. */
@Composable
fun shelfName(shelf: String?): String = when {
    shelf == null -> stringResource(R.string.not_sorted)
    else -> Genre.entries.firstOrNull { it.name == shelf }?.let { stringResource(it.label) } ?: shelf
}

class Named(val title: String, val author: String?)

private val SITES = Regex("""(?i)[_\s(\[-]*(?:www\.)?(?:oceanofpdf\.com|z-?lib(?:rary)?(?:\.\w{2,3})?|libgen(?:\.\w{2,3})?|pdfdrive(?:\.com)?|annas?-archive(?:\.org)?)[_\s)\]-]*""")
private val ENDINGS = Regex("""(?i)[\s_.]*\.(?:epub|pdf|mobi)[\s_]*$""")
private val COPY = Regex("""\s*\(\d{1,2}\)\s*$""")
private val TITLE_WORDS = Regex("""(?i)\b(?:the|of|how|to|a|an|in|on|for|your)\b""")

/** Makes a name out of a file's name: "_Site.com_Deep_Work_-_Cal_Newport (1)" is Deep Work, by Cal Newport. */
private val LANGUAGE = Regex("\\s+(English|German|French|Spanish|Indonesian|Hindi|Arabic)( Edition)?$", RegexOption.IGNORE_CASE)

/**
 * Download sites cut names at about 42 letters, leaving a stump such as "Mindset: The New Psychology of Success Up".
 * Such a title keeps the part before the colon, or loses a last word of three letters or fewer.
 */
fun cutOff(title: String): String {
    var t = title.replace(LANGUAGE, "")
    if (t.length in 40..43) t = if (": " in t) t.substringBefore(": ") else t.substringBeforeLast(' ').takeIf { t.substringAfterLast(' ').length <= 3 } ?: t
    if (t.length > 3 && t.none(Char::isLowerCase)) t = t.lowercase().split(' ').joinToString(" ") { it.replaceFirstChar(Char::uppercase) }
    return t
}

fun tidyName(file: String): Named {
    var name = file.replace(COPY, "").replace(ENDINGS, "")
    name = name.replace(SITES, " ").replace(ENDINGS, "").trim(' ', '_', '-')
    // A slug: words joined by hyphens only.
    val slug = name.none { it == ' ' || it == '_' || it == '+' } && name.count { it == '-' } >= 2
    if (slug) name = name.replace('-', ' ')
    name = name.replace(Regex("(?<=\\w)__(?=\\w)"), ": ").replace('_', ' ').replace('+', ' ').replace(Regex("\\s+"), " ").trim()
    val at = name.lastIndexOf(" - ").takeIf { it > 0 } ?: if (slug) name.lastIndexOf(" by ").takeIf { it > 0 } ?: -1 else -1
    var title = if (at > 0) name.substring(0, at) else name
    var author = if (at > 0) name.substring(at).removePrefix(" - ").removePrefix(" by ").substringBefore(':').trim() else null
    // Some people put the author first.
    if (author != null && TITLE_WORDS.containsMatchIn(author) && !TITLE_WORDS.containsMatchIn(title)) title = author.also { author = title }
    if (author != null && (author.any(Char::isDigit) || author.split(' ').size > 7)) { title = name; author = null }
    return Named(
        cutOff(title.trim()).replaceFirstChar(Char::uppercase).ifEmpty { file },
        author?.split(' ')?.joinToString(" ") { word -> if (word == "and") word else word.replaceFirstChar(Char::uppercase) }?.ifBlank { null },
    )
}
