package com.fjonna.library.agent;

import com.fjonna.library.book.BookStatus;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * English + Albanian keyword catalogs, and keyword-based "does this question mean X" helpers built
 * on {@link EditDistance} and {@link Normalizer} so a small typo ("expesnive", "fantsy"), an
 * inflected Albanian/English word form ("autorët", "librat", "titujt", "authors"), or a filler word
 * wedged in the middle of a phrase ("most REALLY expensive") still matches. Stateless: safe to share
 * a single instance.
 */
public class Vocabulary {

    /**
     * Words skipped when matching a multi-word phrase against a question, and when scoring word
     * overlap against example questions (see {@code AgentService}) - grammar words, hedges and
     * polite filler that carry no intent signal in either language. A phrase's own words are always
     * matched directly first, so marking a word filler here never prevents it from being required by
     * a phrase that explicitly lists it (e.g. "per author" still needs "per" and "author").
     */
    public static final Set<String> FILLER_WORDS = Set.of(
        // English
        "what", "is", "the", "a", "an", "of", "my", "i", "do", "does", "did", "are", "am", "to",
        "in", "on", "for", "and", "it", "this", "that", "have", "has", "me", "you", "your", "we", "us",
        "our", "please", "kindly", "really", "very", "just", "so", "well", "actually", "basically",
        "could", "would", "can", "show", "tell", "know", "want", "like",
        // Albanian
        "cili", "cila", "cilat", "eshte", "jane", "te", "e", "dhe", "per", "ne", "nga", "kam", "ka",
        "kjo", "une", "qe", "pa", "po", "si", "ju", "lutem", "mund");

    // ---- aggregate cues ---------------------------------------------------------------------
    static final List<String> COUNT_WORDS = List.of(
        "how many", "count", "number of", "quantity", "amount", "numri", "sa", "sasia");
    static final List<String> SUM_WORDS = List.of(
        "total", "sum", "altogether", "together", "in total", "spent", "worth", "how much money",
        "bashke", "gjithsej", "gjithe", "vlera totale", "sa kam shpenzuar", "sa vlejne", "sa para");
    static final List<String> AVG_WORDS = List.of("average", "avg", "mean", "mesatar", "mesatarisht", "mesatarja");

    record MinMaxRule(List<String> phrases, Aggregate aggregate, Field defaultField) {
    }

    /** Checked in order: specific phrases (which imply both direction and field) before generic ones. */
    static final List<MinMaxRule> MIN_MAX_RULES = List.of(
        new MinMaxRule(List.of(
            "cheapest", "affordable", "budget", "lowest priced", "e lira", "i lire",
            "lire", "me i liri", "me e lira", "lowest price", "ekonomik",
            "cmimi me i ulet", "cmim te ulet"), Aggregate.MIN, Field.PRICE),
        new MinMaxRule(List.of("shortest", "me i shkurtri", "me e shkurtra"), Aggregate.MIN, Field.PAGES),
        new MinMaxRule(List.of(
            "most expensive", "expensive", "priciest", "costly", "shtrenjte", "e shtrenjta", "i shtrenjti",
            "highest price", "cmimi me i larte", "cmim te larte"), Aggregate.MAX, Field.PRICE),
        new MinMaxRule(List.of(
            "longest", "most pages", "thickest", "biggest", "huge", "me i gjati", "me e gjate",
            "me shume faqe", "faqe me shume"), Aggregate.MAX, Field.PAGES),
        new MinMaxRule(List.of(
            "oldest", "first added", "earliest added", "me te vjetrit", "me i vjetri", "me e vjetra"),
            Aggregate.MIN, Field.CREATED_AT),
        new MinMaxRule(List.of("lowest", "least", "minimum", "me pak", "me i liri"), Aggregate.MIN, Field.PRICE),
        new MinMaxRule(List.of("highest", "maximum", "me shume"), Aggregate.MAX, Field.PRICE)
    );

    /**
     * A request for a book recommendation (as opposed to a query over the user's own books) - routed
     * to {@link com.fjonna.library.recommendation.RecommendationService} instead of the SQL engine.
     * Single-word entries ("recommend", "sugjer") rely on the prefix/stem rule in
     * {@link #matchesKeyword} to also cover "recommends"/"recommendation"/"sugjero"/"sugjeruar", etc.
     */
    static final List<String> RECOMMEND_WORDS = List.of(
        "recommend", "suggest", "what should i read", "what should i read next",
        "something to read", "any book to read", "what to read next",
        "rekomand", "sugjer", "cfare te lexoj", "cfare lexoj",
        "ndonje liber per lexuar", "ndonje liber per te lexuar");

    static final List<String> RECENT_WORDS = List.of(
        "recent", "latest", "newest", "new", "fresh", "just added", "recently added",
        "librat e fundit", "me te fundit", "se fundmi", "libra te rinj", "sapo shtuar", "te rejat");

    // ---- field cues ---------------------------------------------------------------------------
    static final List<String> PAGES_WORDS = List.of("pages", "page", "faqe", "faqet");
    static final List<String> PRICE_WORDS = List.of(
        "price", "cost", "value", "worth", "dollars", "dollar", "euro", "cmim", "kosto", "vlera", "shpenzuar");
    static final List<String> TITLE_WORDS = List.of("title", "titled", "titull", "titullin", "titu");
    static final List<String> AUTHOR_WORDS = List.of("author", "autor", "shkrimtar");
    static final List<String> GENRE_WORDS = List.of("genre", "zhanr", "gjini");
    static final List<String> STATUS_WORDS = List.of("status");

    // ---- grouping / ranking cues ----------------------------------------------------------------
    static final List<String> GROUP_BY_GENRE_WORDS = List.of(
        "per genre", "by genre", "each genre", "genre breakdown", "genres",
        "sipas gjinise", "per gjini", "gjinite", "zhanret", "zhanre");
    static final List<String> GROUP_BY_AUTHOR_WORDS = List.of(
        "per author", "by author", "each author", "per autor", "sipas autorit", "autoret");
    static final List<String> SUPERLATIVE_WORDS = List.of("most", "more", "top", "shume");
    static final List<String> OWNER_RANKING_WORDS = List.of(
        "who owns", "who has", "which user", "which person", "which member", "each user", "per user",
        "kush ka", "cili perdorues", "cili anetar", "secili perdorues");
    static final List<String> POPULAR_WORDS = List.of(
        "popular", "common", "bestsell", "popullor", "popullarizuar", "me i njohur", "me i shitur", "me i lexuar");

    /**
     * The ASC counterpart of {@link #SUPERLATIVE_WORDS}: flips a ranking question ("who has the
     * MOST books" -> "who has the LEAST books") instead of silently answering the opposite of what
     * was asked. Checked alongside {@link #SUPERLATIVE_WORDS} wherever a ranking intent is detected
     * (see {@link SpecParser#isAscendingPhrase}, {@link SpecParser#isPopularGenreQuestion}, and the
     * author branch of {@link SpecParser#groupBy}).
     */
    static final List<String> ASCENDING_WORDS = List.of(
        "least", "fewest", "lowest", "smallest", "less", "minimum",
        "me pak", "me i pakte", "me e pakte", "me te pakte");

    /**
     * First-person possessive/pronoun: present -> scope to the asker's own books even when they're
     * an admin (see {@link SpecParser#isPersonalQuestion}). Never a signal for ownership-ranking or
     * other cross-user admin-only questions - "who owns the most books" has no personal pronoun in
     * either language, so it is unaffected.
     */
    static final List<String> PERSONAL_PRONOUN_WORDS = List.of(
        "my", "mine", "i have", "i own",
        "kam", "kam une", "i imi", "e mia", "te miat", "librat e mi", "librat e mia", "kam lexuar");

    // ---- status cues ----------------------------------------------------------------------------
    static final List<String> TO_READ_WORDS = List.of(
        "to read", "to-read", "unread", "not read", "want to read", "wishlist", "backlog",
        "per te lexuar", "dua te lexoj", "pa lexuar", "per lexim", "per tu lexuar",
        "nuk i kam lexuar", "nuk e kam lexuar", "nuk kam lexuar", "nuk jane lexuar");
    static final List<String> READING_WORDS = List.of("reading", "in progress", "duke lexuar", "ne lexim");
    static final List<String> COMPLETED_WORDS = List.of(
        "completed", "finished", "already read", "have read", "read already",
        "lexuar", "perfunduar", "kam lexuar", "i lexuar");

    /**
     * Explicit "show/list my books" style request - the only generic catch-all for LIST_BOOKS.
     * Requires a genuine book-listing phrase, not just the stray presence of a single word like
     * "book" or "list" inside an otherwise-unrecognized sentence - that used to cause unrelated
     * questions (e.g. "I love reading books") to silently return the full book list with a
     * misleading summary instead of the "I did not understand" fallback. Absent, and nothing else
     * matched -> UNKNOWN, which routes to the generic engine and finally to that fallback.
     */
    static final List<String> GENERIC_BOOK_WORDS = List.of(
        "show my books", "show me my books", "show books", "show me books",
        "list my books", "list books", "all my books", "all books",
        "what books do i have", "which books do i have", "my books",
        // "libr" is the Albanian stem shared by libra/librat/librave/libri (see matchesKeyword's
        // prefix rule) - libër itself normalizes to "liber" and reaches it via EditDistance instead.
        "libr e mi", "libr e mia", "te gjithe libr",
        "trego libr e mi", "tregoni libr e mia", "shfaq libr e mi", "cilat jane libr e mi");

    // ---- column projection cues ("only the authors", "list the titles", "zhanret", etc.) ------------
    static final List<String> PROJECTION_AUTHOR_WORDS = List.of(
        "only the authors", "only authors", "just the authors", "just authors",
        "list the authors", "list authors", "vetem autoret", "emrat e autoreve");
    static final List<String> PROJECTION_TITLE_WORDS = List.of(
        "only the titles", "only titles", "just the titles", "just titles",
        "list the titles", "list titles", "vetem titujt");
    static final List<String> PROJECTION_GENRE_WORDS = List.of(
        "only the genres", "only genres", "just the genres", "just genres",
        "list the genres", "list genres", "zhanret");
    static final List<String> PROJECTION_PRICE_WORDS = List.of(
        "only the prices", "only prices", "just the prices", "just prices",
        "list the prices", "list prices", "vetem cmimet");

    // ---- search markers ---------------------------------------------------------------------------
    static final List<String> SEARCH_MARKERS = List.of(
        "titled", "called", "named", "search for", "find the book", "find book",
        "me titullin", "titullin", "titulli", "quhet", "kerko per", "kerko", "gjej librin");

    // ---- numbers --------------------------------------------------------------------------------
    static final Map<String, Integer> NUMBER_WORDS = Map.ofEntries(
        Map.entry("one", 1), Map.entry("two", 2), Map.entry("three", 3), Map.entry("four", 4),
        Map.entry("five", 5), Map.entry("six", 6), Map.entry("seven", 7), Map.entry("eight", 8),
        Map.entry("nine", 9), Map.entry("ten", 10), Map.entry("eleven", 11), Map.entry("twelve", 12),
        Map.entry("thirteen", 13), Map.entry("fourteen", 14), Map.entry("fifteen", 15),
        Map.entry("sixteen", 16), Map.entry("seventeen", 17), Map.entry("eighteen", 18),
        Map.entry("nineteen", 19), Map.entry("twenty", 20),
        Map.entry("nje", 1), Map.entry("dy", 2), Map.entry("tre", 3), Map.entry("kater", 4),
        Map.entry("pese", 5), Map.entry("gjashte", 6), Map.entry("shtate", 7), Map.entry("tete", 8),
        Map.entry("nente", 9), Map.entry("dhjete", 10));

    private static final Pattern DIGITS = Pattern.compile("\\b(\\d{1,2})\\b");
    private static final Pattern NUMBER_WORD = Pattern.compile("\\b(" + String.join("|", NUMBER_WORDS.keySet()) + ")\\b");

    /**
     * Exact-token markers used only to pick which language to answer in. Deliberately excludes
     * short words that collide with real English usage in this app (e.g. "per" in "per genre",
     * "a"/"e"/"ne" as English letters/words) - a false positive here would answer an English
     * question in Albanian, which is worse than an occasional missed Albanian question.
     */
    private static final List<String> ALBANIAN_MARKERS = List.of(
        "sa", "libra", "liber", "librat", "libri", "librin", "librit", "kam", "kush", "cili", "cila",
        "cilat", "eshte", "jane", "nuk", "nga", "autor", "gjini", "zhanr", "zhanret", "shtrenjte",
        "lire", "mesatar", "mesatarisht", "bashke", "gjithe", "perfunduar", "lexuar", "lexoj", "faqe",
        "cmim", "kosto", "vlera", "te", "dhe", "kjo", "une", "ka", "qe", "pa", "mbi", "nen", "kerko",
        "gjej", "secili", "cdo", "keni", "ke", "duke", "shfaq", "trego", "tregoni");

    /** True if the question looks Albanian (see {@link #ALBANIAN_MARKERS}); otherwise treated as English. */
    public static boolean isAlbanian(String question) {
        for (String word : Normalizer.words(Normalizer.normalize(question))) {
            if (ALBANIAN_MARKERS.contains(word)) return true;
        }
        return false;
    }

    /** True if any of the phrases appears in {@code q} as a keyword match (see {@link #fuzzyContains}). */
    public boolean any(String q, Collection<String> phrases) {
        for (String phrase : phrases) {
            if (fuzzyContains(q, phrase)) return true;
        }
        return false;
    }

    /**
     * Keyword-based phrase match: every word of {@code phrase} must appear in {@code q}, in order,
     * each matched via {@link #matchesKeyword} (exact, prefix/stem, or a typo-tolerant edit distance)
     * - but unlike a plain contiguous scan, filler words (see {@link #FILLER_WORDS}) between two
     * phrase words are skipped rather than breaking the match, so "most REALLY expensive" still
     * matches "most expensive". A non-filler word that doesn't match the expected phrase word still
     * breaks that attempt, so this stays a targeted relaxation, not a bag-of-words search.
     */
    public boolean fuzzyContains(String q, String phrase) {
        String[] qWords = q.trim().isEmpty() ? new String[0] : q.trim().split("\\s+");
        String[] pWords = phrase.split("\\s+");
        for (int start = 0; start < qWords.length; start++) {
            if (matchesFrom(qWords, start, pWords)) return true;
        }
        return false;
    }

    private boolean matchesFrom(String[] qWords, int start, String[] pWords) {
        int qi = start;
        for (String pWord : pWords) {
            boolean matched = false;
            while (qi < qWords.length) {
                String typed = Normalizer.stripPunctuation(qWords[qi]);
                qi++;
                if (matchesKeyword(typed, pWord)) {
                    matched = true;
                    break;
                }
                if (!FILLER_WORDS.contains(typed)) return false;
            }
            if (!matched) return false;
        }
        return true;
    }

    /**
     * True if {@code typed} and {@code reference} are the same keyword: identical, one a prefix of
     * the other (the shorter side must be at least 4 letters, so this only bridges real inflections -
     * "author"/"authors", "autor"/"autorët" - never short unrelated words), or within
     * {@link EditDistance}'s typo tolerance. Used for every keyword/phrase comparison in this class
     * except {@link #matchExplicitField} (see {@link #matchesFieldWord}).
     */
    public static boolean matchesKeyword(String typed, String reference) {
        if (typed.equals(reference)) return true;
        String shorter = typed.length() <= reference.length() ? typed : reference;
        String longer = typed.length() <= reference.length() ? reference : typed;
        if (shorter.length() >= 4 && longer.startsWith(shorter)) return true;
        return EditDistance.closeEnough(typed, reference);
    }

    /**
     * Stricter sibling of {@link #matchesKeyword} (exact or prefix/stem only, no loose edit-distance
     * fallback) used only by {@link #matchExplicitField}: that method picks which column an aggregate
     * applies to, so a false positive there silently redirects the query - unlike every other check in
     * this class, where one fuzzy keyword is just one signal among several. This is what keeps a
     * short collision like "most" ~ "cost" (now within {@link EditDistance}'s widened 4-letter
     * tolerance) from turning "who owns the most books" into a price aggregate.
     */
    private static boolean matchesFieldWord(String typed, String reference) {
        if (typed.equals(reference)) return true;
        String shorter = typed.length() <= reference.length() ? typed : reference;
        String longer = typed.length() <= reference.length() ? reference : typed;
        return shorter.length() >= 4 && longer.startsWith(shorter);
    }

    private boolean containsFieldWord(String q, Collection<String> phrases) {
        String[] qWords = q.trim().isEmpty() ? new String[0] : q.trim().split("\\s+");
        for (String phrase : phrases) {
            if (phrase.indexOf(' ') >= 0) {
                if (fuzzyContains(q, phrase)) return true;
                continue;
            }
            for (String qWord : qWords) {
                if (matchesFieldWord(Normalizer.stripPunctuation(qWord), phrase)) return true;
            }
        }
        return false;
    }

    public BookStatus matchStatus(String q) {
        if (any(q, TO_READ_WORDS)) return BookStatus.TO_READ;
        if (any(q, READING_WORDS)) return BookStatus.READING;
        if (any(q, COMPLETED_WORDS)) return BookStatus.COMPLETED;
        return null;
    }

    public Field matchExplicitField(String q) {
        if (containsFieldWord(q, PAGES_WORDS)) return Field.PAGES;
        if (containsFieldWord(q, PRICE_WORDS)) return Field.PRICE;
        if (containsFieldWord(q, AUTHOR_WORDS)) return Field.AUTHOR;
        if (containsFieldWord(q, GENRE_WORDS)) return Field.GENRE;
        if (containsFieldWord(q, TITLE_WORDS)) return Field.TITLE;
        if (containsFieldWord(q, STATUS_WORDS)) return Field.STATUS;
        return null;
    }

    public Integer matchNumber(String q) {
        var d = DIGITS.matcher(q);
        if (d.find()) return Integer.parseInt(d.group(1));
        var w = NUMBER_WORD.matcher(q);
        if (w.find()) return NUMBER_WORDS.get(w.group(1));
        return null;
    }

    /**
     * Returns the longest known value (genre/author, lowercase) that appears in {@code q}, exactly or
     * with a per-word typo tolerance ("fantsy" ~ "fantasy"). User-supplied text, but it is only ever
     * used as a bound parameter value downstream - never concatenated into SQL. Falls back to
     * matching just the last word of a multi-word value (e.g. "Orwell" for "George Orwell") so a
     * question naming only a surname still resolves to the full stored name.
     */
    public String findKnownValue(String q, Collection<String> known) {
        String full = bestMatch(q, known, false);
        return full != null ? full : bestMatch(q, known, true);
    }

    private String bestMatch(String q, Collection<String> known, boolean lastWordOnly) {
        String best = null;
        for (String k : known) {
            if (k == null || k.isBlank()) continue;
            String kLower = k.toLowerCase(Locale.ROOT);
            String kNorm = Normalizer.normalize(kLower);
            String candidate = kNorm;
            if (lastWordOnly) {
                String[] parts = kNorm.split("\\s+");
                if (parts.length < 2 || parts[parts.length - 1].length() < 4) continue;
                candidate = parts[parts.length - 1];
            }
            if (fuzzyContains(q, candidate) && (best == null || kLower.length() > best.length())) {
                best = kLower;
            }
        }
        return best;
    }
}
