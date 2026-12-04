package com.fjonna.library.agent;

import com.fjonna.library.agent.AgentRepository.Filter;
import com.fjonna.library.agent.AgentRepository.Sort;
import com.fjonna.library.agent.AgentRepository.Table;
import com.fjonna.library.agent.QueryParser.Parsed;
import com.fjonna.library.book.BookStatus;
import com.fjonna.library.recommendation.RecommendationItem;
import com.fjonna.library.recommendation.RecommendationService;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Random;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AgentService {

    private static final int MAX_ROWS = 50;
    private static final int MAX_EXAMPLES_USER = 6;
    private static final int MAX_EXAMPLES_ADMIN = 8;
    private static final Random RANDOM = new Random();

    /** Minimum keyword-overlap score (see {@link #wordOverlap}) before a fuzzy match counts at all. */
    private static final int MIN_MATCH_SCORE = 2;

    /** Safe for any user to ask: never ranks or lists other users. */
    public static final List<String> COMMON_EXAMPLES = List.of(
        "Show the five most expensive books",
        "Show my cheapest 3 books",
        "How many books have I completed?",
        "Show books I am currently reading",
        "How many books per genre?",
        "What is the total value of my books?",
        "Show my longest books",
        "Show books under $20",
        "What is the average price of my books?",
        "Which author has the most books?",
        "Show my most recent books",
        "Find the book titled Dune",
        "Cilat janë librat më të shtrenjtë?",
        "Sa libra kam?",
        "Librat më të fundit",
        "Kërko librin me titullin Dune",
        "Recommend me a book",
        "Çfarë të lexoj tani?");

    /** Only shown to admins: these rank or list information about other users. */
    public static final List<String> ADMIN_ONLY_EXAMPLES = List.of(
        "Who owns the most books?",
        "Which is the most popular book?",
        "Kush ka më shumë libra?");

    private final QueryParser parser;
    private final AgentRepository repo;
    private final RecommendationService recommendationService;

    /** Pure helpers for the generic (slot-based) engine used once the legacy intent lookup says UNKNOWN. */
    private final SpecParser specHelper = new SpecParser();
    private final SqlBuilder sqlBuilder = new SqlBuilder();
    private final SummaryFormatter summaryFormatter = new SummaryFormatter();

    /** Role-aware, shuffled subset for the "examples" endpoint and chip suggestions. */
    public List<String> examples(boolean admin) {
        return pickExamples(admin, admin ? MAX_EXAMPLES_ADMIN : MAX_EXAMPLES_USER);
    }

    private List<String> pickExamples(boolean admin, int max) {
        List<String> pool = new ArrayList<>(COMMON_EXAMPLES);
        if (admin) pool.addAll(ADMIN_ONLY_EXAMPLES);
        return pickFrom(pool, max);
    }

    private List<String> pickFrom(List<String> pool, int max) {
        List<String> copy = new ArrayList<>(pool);
        Collections.shuffle(copy, RANDOM);
        return copy.subList(0, Math.min(max, copy.size()));
    }

    @Transactional(readOnly = true)
    public QueryResult answer(UUID userId, boolean admin, String question) {
        // A first-person possessive/pronoun ("my", "kam", "librat e mi", ...) scopes an admin's own
        // question to their own books too - admin-only cross-user questions (MOST_BOOKS_OWNER, a
        // GroupBy.USER breakdown, ...) have no scope to narrow and stay global regardless; see their
        // branches below and in handleUnknown().
        boolean personal = specHelper.isPersonalQuestion(question);
        boolean global = admin && !personal;
        UUID scope = global ? null : userId;
        List<String> genres = repo.genres(scope);
        List<String> authors = repo.authors(scope);
        Parsed p = parser.parse(question, genres, authors);
        Filter f = new Filter(scope, p.genre(), p.author(), p.status());
        int limit = p.limit() == null ? 0 : Math.min(Math.max(p.limit(), 1), MAX_ROWS);
        int top = limit == 0 ? 5 : limit;
        boolean albanian = Vocabulary.isAlbanian(question);
        String understood = understoodAs(p, global);

        boolean ascending = p.direction() == QuerySpec.Direction.ASC;
        return switch (p.intent()) {
            case MOST_BOOKS_OWNER -> admin ? owners(understood, top, ascending, albanian) : adminOnly();
            case MOST_POPULAR_BOOK -> popular(understood, top, ascending, albanian);
            case MOST_POPULAR_GENRE -> {
                Table t = repo.genreBreakdown(f, p.direction());
                String title = ascending ? "Least popular genre" : "Most popular genre";
                yield result(p, understood, title, t, popularGenreSentence(t, global, albanian, ascending));
            }
            case TOP_EXPENSIVE -> {
                Table t = repo.books(f, global, Sort.PRICE_DESC, top);
                yield result(p, understood, "Most expensive books", t,
                    rankedListSentence(t, p, global, albanian, "most expensive", "më të shtrenjtë",
                        "priced books", "libra me çmim"));
            }
            case CHEAPEST -> {
                Table t = repo.books(f, global, Sort.PRICE_ASC, top);
                yield result(p, understood, "Cheapest books", t,
                    rankedListSentence(t, p, global, albanian, "cheapest", "më të lirë",
                        "priced books", "libra me çmim"));
            }
            case LONGEST -> {
                Table t = repo.books(f, global, Sort.PAGES_DESC, top);
                yield result(p, understood, "Longest books", t,
                    rankedListSentence(t, p, global, albanian, "longest", "më të gjatë",
                        "books with a page count", "libra me numër faqesh"));
            }
            case RECENT_BOOKS -> {
                Table t = repo.books(f, global, Sort.NEWEST, top);
                yield result(p, understood, "Most recent books", t,
                    rankedListSentence(t, p, global, albanian, "most recent", "më të fundit",
                        "books", "libra"));
            }
            case TOTAL_VALUE -> {
                Table t = repo.totalValue(f);
                List<Object> r = t.rows().get(0);
                yield result(p, understood, "Total value", t, totalValueSentence(
                    r.get(0), ((Number) r.get(1)).longValue(), p, global, albanian));
            }
            case COUNT_BOOKS -> {
                Table t = repo.count(f);
                long count = ((Number) t.rows().get(0).get(0)).longValue();
                yield result(p, understood, "Book count", t, countSentence(count, p, global, albanian));
            }
            case GENRE_BREAKDOWN -> {
                Table t = repo.genreBreakdown(f);
                yield result(p, understood, "Books per genre", t, genreBreakdownSentence(t, p, global, albanian));
            }
            case LIST_BOOKS -> {
                Table t = repo.books(f, global, Sort.NEWEST, limit == 0 ? MAX_ROWS : limit);
                yield result(p, understood, "Books", t,
                    rankedListSentence(t, p, global, albanian, null, null, "books", "libra"));
            }
            case BOOKS_UNDER_PRICE -> {
                Table t = repo.booksUnderPrice(f, global, p.price(), MAX_ROWS);
                yield result(p, understood, "Books under " + p.price(), t,
                    booksUnderPriceSentence(t, p, global, albanian));
            }
            case AVERAGE_PRICE -> {
                Table t = repo.averagePrice(f);
                List<Object> r = t.rows().get(0);
                boolean noPricedBooks = ((Number) r.get(1)).longValue() == 0;
                yield result(p, understood, "Average price", t,
                    averagePriceSentence(r.get(0), ((Number) r.get(1)).longValue(), noPricedBooks, p, global, albanian));
            }
            case TOP_AUTHOR -> {
                Table t = repo.topAuthor(f, top, p.direction());
                String title = ascending ? "Author with the fewest books" : "Author with the most books";
                yield result(p, understood, title, t, topAuthorSentence(t, p, global, albanian));
            }
            case SEARCH_TITLE -> {
                Table t = repo.searchTitle(f, global, p.searchText(), MAX_ROWS);
                yield result(p, understood, "Search results", t, searchTitleSentence(t, p, global, albanian));
            }
            case RECOMMEND -> recommend(understood, userId, albanian);
            case UNKNOWN -> handleUnknown(question, genres, authors, scope, admin, global, albanian);
        };
    }

    /**
     * The legacy intent lookup gave up: try the general slot-based engine (any aggregate/field/
     * filter/groupBy combination {@link SpecParser} can recognize) before giving up for good.
     */
    private QueryResult handleUnknown(String question, List<String> genres, List<String> authors,
                                       UUID scope, boolean admin, boolean global, boolean albanian) {
        QuerySpec spec = parser.toSpec(question, genres, authors);
        if (specHelper.isEmpty(spec)) {
            return resolveFuzzyMatch(admin, question, albanian);
        }
        if (spec.groupBy() == GroupBy.USER) {
            // Comparing users against each other is inherently cross-user - a personal pronoun
            // elsewhere in the question can't narrow it to "just me", so this ignores `global` and
            // always runs library-wide once the admin-only gate passes.
            if (!admin) return adminOnly();
            // This per-user scalar ranking (e.g. "which user has spent the least money") has no
            // dedicated Intent - the generic engine always sorts it DESC ("most"). Flipping that
            // ordering correctly would also need its wording to say "fewest"/"lowest" instead of the
            // hardcoded "most" in SummaryFormatter#groupSummary, which it does not - so rather than
            // silently answering with the opposite of what was asked, decline politely.
            if (specHelper.isAscendingPhrase(question)) {
                return notUnderstoodResult(albanian, pickExamples(admin, 3));
            }
            Table t = repo.run(sqlBuilder.build(spec, null, true));
            return genericResult(spec, true, albanian, t);
        }
        Table t = repo.run(sqlBuilder.build(spec, scope, global));
        return genericResult(spec, global, albanian, t);
    }

    private QueryResult genericResult(QuerySpec spec, boolean global, boolean albanian, Table t) {
        String understood = summaryFormatter.understoodAs(spec, global);
        String title = summaryFormatter.title(spec);
        String label = "QUERY_" + spec.aggregate()
            + (spec.field() != null ? "_" + spec.field() : "")
            + (spec.groupBy() != null ? "_BY_" + spec.groupBy() : "");
        String summary = spec.groupBy() != null
            ? summaryFormatter.groupSummary(spec, global, albanian, t)
            : switch (spec.aggregate()) {
                case SUM, AVG, MIN, MAX -> {
                    List<Object> row = t.rows().get(0);
                    yield summaryFormatter.scalarSummary(spec, global, albanian, row.get(0), ((Number) row.get(1)).longValue());
                }
                case COUNT -> summaryFormatter.countSummary(spec, global, albanian, ((Number) t.rows().get(0).get(0)).longValue());
                case LIST -> summaryFormatter.listSummary(spec, global, albanian, t);
                case GROUP_COUNT -> summaryFormatter.groupSummary(spec, global, albanian, t);
            };
        return new QueryResult(label, understood, title, summary, t.columns(), t.rows(), false);
    }

    /**
     * No deterministic signal at all: try a keyword-based fuzzy match - ignoring filler words,
     * tolerant of typos and inflected word forms (see {@link Vocabulary}) - against the known
     * example questions, in the question's own language, and apply three confidence tiers:
     * <ul>
     *   <li>nothing clears {@link #MIN_MATCH_SCORE} -> the plain "I did not understand" reply with a
     *       handful of example questions ({@link #notUnderstoodResult});</li>
     *   <li>otherwise -> a two-option "Did you mean ... or ...?" ({@link #didYouMeanEither}), never
     *       auto-executed. By construction the deterministic parser already failed on this question,
     *       so even a single standout match is still only a fuzzy guess, not a confident answer - a
     *       "clear winner" only ever comes from the deterministic parser succeeding outright, which
     *       the wider matching in {@link Vocabulary} now lets happen for far more real phrasings than
     *       before, without this fallback layer ever needing to execute an unverified guess.</li>
     * </ul>
     */
    private QueryResult resolveFuzzyMatch(boolean admin, String question, boolean albanian) {
        List<String> pool = new ArrayList<>(COMMON_EXAMPLES);
        if (admin) pool.addAll(ADMIN_ONLY_EXAMPLES);
        List<String> inLanguage = pool.stream().filter(e -> Vocabulary.isAlbanian(e) == albanian).toList();
        List<String> candidates = inLanguage.isEmpty() ? pool : inLanguage;

        List<String> qWords = Normalizer.words(Normalizer.normalize(question));
        List<String> ranked = rankByCloseness(qWords, candidates);
        int topScore = ranked.isEmpty() ? 0 : wordOverlap(qWords, ranked.get(0));

        if (topScore < MIN_MATCH_SCORE || ranked.size() < 2) {
            return notUnderstoodResult(albanian, pickFrom(candidates, 3));
        }
        return didYouMeanEither(albanian, ranked.get(0), ranked.get(1));
    }

    private QueryResult didYouMeanEither(boolean albanian, String optionA, String optionB) {
        String summary = albanian
            ? "A doje të pyesje: \"" + optionA + "\" apo \"" + optionB + "\"?"
            : "Did you mean: \"" + optionA + "\" or \"" + optionB + "\"?";
        String understood = albanian ? "Pyetje e paqartë" : "That question is ambiguous";
        String title = albanian ? "Dy pyetje të mundshme" : "Two possible questions";
        List<List<Object>> rows = List.of(List.<Object>of(optionA), List.<Object>of(optionB));
        return new QueryResult(Intent.UNKNOWN.name(), understood, title, summary,
            List.of("Example questions"), rows, true);
    }

    private QueryResult notUnderstoodResult(boolean albanian, List<String> examples) {
        String summary = albanian ? "Provo një nga këto pyetje." : "Try one of these questions.";
        String understood = albanian ? "Nuk e kuptova këtë pyetje" : "I could not understand that question";
        String title = albanian ? "Nuk e kuptova" : "I did not understand that";
        return new QueryResult(Intent.UNKNOWN.name(), understood, title, summary,
            List.of("Example questions"), examples.stream().map(e -> List.<Object>of(e)).toList(), true);
    }

    /** Deterministic, stable-sorted by how many of the question's words fuzzy-match each example's words. */
    private List<String> rankByCloseness(List<String> qWords, List<String> pool) {
        List<String> sorted = new ArrayList<>(pool);
        sorted.sort((a, b) -> Integer.compare(wordOverlap(qWords, b), wordOverlap(qWords, a)));
        return sorted;
    }

    private int wordOverlap(List<String> qWords, String example) {
        List<String> exWords = Normalizer.words(Normalizer.normalize(example));
        int score = 0;
        for (String qw : qWords) {
            if (Vocabulary.FILLER_WORDS.contains(qw)) continue;
            for (String ew : exWords) {
                if (Vocabulary.FILLER_WORDS.contains(ew)) continue;
                if (Vocabulary.matchesKeyword(qw, ew)) {
                    score++;
                    break;
                }
            }
        }
        return score;
    }

    private QueryResult owners(String understood, int top, boolean ascending, boolean albanian) {
        Table t = repo.topOwners(top, ascending ? QuerySpec.Direction.ASC : QuerySpec.Direction.DESC);
        String summary;
        if (t.rows().isEmpty()) {
            summary = "There are no users yet.";
        } else {
            Object topValue = t.rows().get(0).get(1);
            List<String> tiedOwners = new ArrayList<>();
            for (List<Object> row : t.rows()) {
                if (!Objects.equals(row.get(1), topValue)) break;
                tiedOwners.add(String.valueOf(row.get(0)));
            }
            long count = ((Number) topValue).longValue();
            if (tiedOwners.size() > 1) {
                summary = albanian
                    ? SummaryFormatter.joinNames(tiedOwners, true) + " kanë nga " + count
                        + " " + (count == 1 ? "libër" : "libra") + " secili."
                    : SummaryFormatter.joinNames(tiedOwners, false) + " are tied with " + count
                        + " " + (count == 1 ? "book" : "books") + " each.";
            } else if (ascending) {
                summary = tiedOwners.get(0) + " owns the fewest books (" + topValue + ").";
            } else {
                summary = tiedOwners.get(0) + " owns the most books (" + topValue + ").";
            }
        }
        String title = ascending ? "Users with the fewest books" : "Users with the most books";
        return new QueryResult(Intent.MOST_BOOKS_OWNER.name(), understood, title, summary, t.columns(), t.rows(), false);
    }

    private QueryResult popular(String understood, int top, boolean ascending, boolean albanian) {
        Table t = repo.popularBooks(top, ascending ? QuerySpec.Direction.ASC : QuerySpec.Direction.DESC);
        String summary;
        if (t.rows().isEmpty()) {
            summary = "There are no books yet.";
        } else {
            Object topValue = t.rows().get(0).get(2);
            List<String> tiedTitles = new ArrayList<>();
            for (List<Object> row : t.rows()) {
                if (!Objects.equals(row.get(2), topValue)) break;
                tiedTitles.add(String.valueOf(row.get(0)));
            }
            if (tiedTitles.size() > 1) {
                long count = ((Number) topValue).longValue();
                List<String> quoted = tiedTitles.stream().map(title -> "'" + title + "'").toList();
                summary = albanian
                    ? SummaryFormatter.joinNames(quoted, true) + " zotërohen nga " + count + " përdorues secili."
                    : SummaryFormatter.joinNames(quoted, false) + " are tied, each owned by " + count
                        + " " + (count == 1 ? "user" : "users") + ".";
            } else if (ascending) {
                summary = "The least popular book is '" + t.rows().get(0).get(0) + "' by " + t.rows().get(0).get(1)
                    + ", owned by " + topValue + " user(s).";
            } else {
                summary = "The most popular book is '" + t.rows().get(0).get(0) + "' by " + t.rows().get(0).get(1)
                    + ", owned by " + topValue + " user(s).";
            }
        }
        String title = ascending ? "Least popular books" : "Most popular books";
        return new QueryResult(Intent.MOST_POPULAR_BOOK.name(), understood, title, summary, t.columns(), t.rows(), false);
    }

    /**
     * A request for a book recommendation (e.g. "recommend me a book", "çfarë të lexoj") - delegates
     * to {@link RecommendationService} for the asking user's own history, never admin-global, since a
     * recommendation is inherently personal regardless of who is asking.
     */
    private QueryResult recommend(String understood, UUID userId, boolean albanian) {
        List<RecommendationItem> items = recommendationService.recommend(userId);
        String title = albanian ? "Rekomandime librash" : "Book recommendations";
        List<String> columns = List.of("Title", "Author", "Genre");
        List<List<Object>> rows = items.stream()
            .map(r -> List.<Object>of(r.title(), r.author(), r.genre()))
            .toList();
        return new QueryResult(Intent.RECOMMEND.name(), understood, title, recommendSentence(items, albanian),
            columns, rows, false);
    }

    private String recommendSentence(List<RecommendationItem> items, boolean albanian) {
        if (items.isEmpty()) {
            return albanian
                ? "Nuk kemi ende rekomandime për ty - shto disa libra dhe shiko faqen Recommended për më shumë."
                : "We don't have any recommendations for you yet - add a few books and check the Recommended page for more.";
        }
        return albanian
            ? "Këtu janë disa libra që mund të të pëlqejnë - shiko faqen Recommended për më shumë detaje."
            : "Here are some books you might like - see the Recommended page for more detail.";
    }

    /** A regular user asked a question that ranks/lists other users (admin-only). */
    private QueryResult adminOnly() {
        List<String> picked = pickExamples(false, 3);
        return new QueryResult(Intent.MOST_BOOKS_OWNER.name(), "Question about other users", "Not available",
            "This question is about other users, and only admins can see that. Try asking about your own books instead.",
            List.of("Example questions"), picked.stream().map(e -> List.<Object>of(e)).toList(), true);
    }

    private QueryResult result(Parsed p, String understood, String title, Table t, String summary) {
        return new QueryResult(p.intent().name(), understood, title, summary, t.columns(), t.rows(), false);
    }

    // ==================================================================================
    // Human-readable summary sentences. Filters are woven in as plain language (never
    // "status=COMPLETED"/"genre=X"), in English or Albanian depending on `albanian`
    // (see Vocabulary#isAlbanian). understoodAs() below is the one exception: it stays
    // in its original key=value shape because the frontend parses it (never displays it)
    // to build follow-up question chips.
    // ==================================================================================

    /** English trailing filter words, in reading order: status (unless COMPLETED, see {@link #enPrefix}), genre, author. */
    private List<String> enTrailingParts(Parsed p) {
        List<String> parts = new ArrayList<>();
        if (p.status() == BookStatus.READING) parts.add("currently reading");
        if (p.status() == BookStatus.TO_READ) parts.add("to read");
        if (p.genre() != null) parts.add("in " + SummaryFormatter.capitalize(p.genre()));
        if (p.author() != null) parts.add("by " + SummaryFormatter.titleCase(p.author()));
        return parts;
    }

    /** "completed " when that's the status filter (reads better before the noun), else "". */
    private String enPrefix(Parsed p) {
        return p.status() == BookStatus.COMPLETED ? "completed " : "";
    }

    /** Albanian trailing filter words: status, genre, author - Albanian adjectives follow the noun. */
    private List<String> alTrailingParts(Parsed p, boolean singularStatus) {
        List<String> parts = new ArrayList<>();
        if (p.status() != null) {
            String label = SummaryFormatter.statusLabel(p.status(), true);
            parts.add(singularStatus && label.endsWith("a") ? label.substring(0, label.length() - 1) : label);
        }
        if (p.genre() != null) parts.add("nga zhanri " + SummaryFormatter.capitalize(p.genre()));
        if (p.author() != null) parts.add("nga " + SummaryFormatter.titleCase(p.author()));
        return parts;
    }

    private String countSentence(long count, Parsed p, boolean global, boolean albanian) {
        if (albanian) {
            if (count == 0) {
                String phrase = String.join(" dhe ", alTrailingParts(p, true));
                String suffix = phrase.isEmpty() ? "" : " " + phrase;
                return global ? "Nuk ka asnjë libër" + suffix + " në bibliotekë." : "Nuk ke asnjë libër" + suffix + ".";
            }
            String phrase = String.join(" dhe ", alTrailingParts(p, false));
            String noun = count == 1 ? "libër" : "libra";
            String base = (global ? "Ka " : "Ke ") + count + " " + noun + (phrase.isEmpty() ? "" : " " + phrase);
            return global ? base + " në bibliotekë." : base + ".";
        }
        String prefix = enPrefix(p);
        List<String> trailing = enTrailingParts(p);
        if (count == 0 && prefix.isEmpty() && trailing.isEmpty()) {
            return global ? "There are no books in the library yet." : "You don't have any books yet.";
        }
        String trailingPhrase = trailing.isEmpty() ? "" : " " + String.join(" and ", trailing);
        String noun = count == 1 ? "book" : "books";
        return global
            ? "There are " + count + " " + prefix + noun + trailingPhrase + " in the library."
            : "You have " + count + " " + prefix + noun + trailingPhrase + ".";
    }

    /** Shared by TOP_EXPENSIVE/CHEAPEST/LONGEST/RECENT_BOOKS/LIST_BOOKS: narrate the table, not one row of it. */
    private String rankedListSentence(Table t, Parsed p, boolean global, boolean albanian,
                                       String enAdjective, String alAdjective, String emptyNounEn, String emptyNounAl) {
        if (t.rows().isEmpty()) {
            if (albanian) {
                String phrase = String.join(" dhe ", alTrailingParts(p, true));
                String noun = phrase.isEmpty() ? emptyNounAl : emptyNounAl + " " + phrase;
                return global ? "Nuk ka " + noun + " në bibliotekë." : "Nuk ke " + noun + ".";
            }
            List<String> trailing = enTrailingParts(p);
            String prefix = enPrefix(p);
            String noun = (prefix + emptyNounEn).trim();
            if (!trailing.isEmpty()) noun = noun + " " + String.join(" and ", trailing);
            return global ? "There are no " + noun + " in the library yet." : "You don't have any " + noun + " yet.";
        }
        int count = t.rows().size();
        if (albanian) {
            String phrase = String.join(" dhe ", alTrailingParts(p, false));
            String noun = count == 1 ? "libri" : "librat";
            String adjPart = alAdjective == null ? "" : " " + alAdjective;
            String scope = global ? " në bibliotekë" : " e tu";
            String filterPart = phrase.isEmpty() ? "" : " " + phrase;
            return count + " " + noun + adjPart + scope + filterPart + " janë më poshtë.";
        }
        String prefix = enPrefix(p);
        List<String> trailing = enTrailingParts(p);
        String trailingPhrase = trailing.isEmpty() ? "" : " " + String.join(" and ", trailing);
        String noun = count == 1 ? "book" : "books";
        String adjPart = enAdjective == null ? "" : " " + enAdjective;
        String who = global ? "The" : "Your";
        String where = global ? " in the library" : "";
        return who + " " + count + adjPart + " " + prefix + noun + trailingPhrase + where + " are shown below.";
    }

    private String totalValueSentence(Object total, long count, Parsed p, boolean global, boolean albanian) {
        if (albanian) {
            String phrase = String.join(" dhe ", alTrailingParts(p, count == 0));
            String suffix = phrase.isEmpty() ? "" : " " + phrase;
            if (count == 0) {
                return global ? "Nuk ka asnjë libër" + suffix + " në bibliotekë." : "Nuk ke asnjë libër" + suffix + ".";
            }
            String scope = global ? "në bibliotekë" : "librat e tu";
            return "Vlera totale e " + scope + suffix + ": " + total + " nga " + SummaryFormatter.pluralizeAl(count, "libër", "libra") + ".";
        }
        String prefix = enPrefix(p);
        List<String> trailing = enTrailingParts(p);
        String trailingPhrase = trailing.isEmpty() ? "" : " " + String.join(" and ", trailing);
        if (count == 0) {
            return global
                ? "There are no " + prefix + "books" + trailingPhrase + " in the library yet."
                : "You don't have any " + prefix + "books" + trailingPhrase + " yet.";
        }
        String where = global ? "in the whole library" : "in your library";
        return "Total value " + where + trailingPhrase + ": " + total + " across " + SummaryFormatter.pluralize(count, "book") + ".";
    }

    private String genreBreakdownSentence(Table t, Parsed p, boolean global, boolean albanian) {
        int count = t.rows().size();
        if (albanian) {
            String phrase = String.join(" dhe ", alTrailingParts(p, count == 0));
            if (count == 0) {
                String suffix = phrase.isEmpty() ? "" : " " + phrase;
                return global ? "Nuk ka asnjë libër" + suffix + " në bibliotekë." : "Nuk ke asnjë libër" + suffix + ".";
            }
            String scope = global ? "në bibliotekë" : "te librat e tu";
            String suffix = phrase.isEmpty() ? "" : " " + phrase;
            return "Ka " + SummaryFormatter.pluralizeAl(count, "zhanër", "zhanre") + suffix + " " + scope + ".";
        }
        List<String> trailing = enTrailingParts(p);
        String trailingPhrase = trailing.isEmpty() ? "" : " " + String.join(" and ", trailing);
        if (count == 0) {
            return global ? "There are no books in the library yet." : "You don't have any books yet.";
        }
        String where = global ? "in the whole library" : "in your library";
        return SummaryFormatter.pluralize(count, "genre") + " " + where + trailingPhrase + ".";
    }

    private String booksUnderPriceSentence(Table t, Parsed p, boolean global, boolean albanian) {
        int count = t.rows().size();
        if (albanian) {
            if (count == 0) {
                return global
                    ? "Nuk ka libra me çmim deri në $" + p.price() + " në bibliotekë."
                    : "Nuk ke libra me çmim deri në $" + p.price() + ".";
            }
            String scope = global ? "në bibliotekë" : "që ke";
            return SummaryFormatter.pluralizeAl(count, "libër", "libra") + " me çmim deri në $" + p.price() + " " + scope + ".";
        }
        String where = global ? "in the whole library" : "in your library";
        if (count == 0) {
            return "No books priced at or under $" + p.price() + " found " + where + ".";
        }
        return "Found " + SummaryFormatter.pluralize(count, "book") + " priced at or under $" + p.price() + " " + where + ".";
    }

    private String averagePriceSentence(Object average, long count, boolean noPricedBooks, Parsed p, boolean global, boolean albanian) {
        if (albanian) {
            if (noPricedBooks) return global ? "Ende nuk ka libra me çmim në bibliotekë." : "Ende nuk ke asnjë libër me çmim.";
            String scope = global ? "në bibliotekë" : "e librave të tu";
            return "Çmimi mesatar " + scope + ": " + average + " nga " + SummaryFormatter.pluralizeAl(count, "libër", "libra") + " me çmim.";
        }
        if (noPricedBooks) return "You don't have any books with a price yet.";
        String where = global ? "in the whole library" : "in your library";
        return "Average price " + where + ": " + average + " across " + SummaryFormatter.pluralize(count, "priced book") + ".";
    }

    private String topAuthorSentence(Table t, Parsed p, boolean global, boolean albanian) {
        if (t.rows().isEmpty()) {
            if (albanian) return global ? "Nuk ka ende libra në bibliotekë." : "Nuk ke ende asnjë libër.";
            return global ? "There are no books in the library yet." : "You don't have any books yet.";
        }
        Object topValue = t.rows().get(0).get(1);
        List<String> tiedAuthors = new ArrayList<>();
        for (List<Object> row : t.rows()) {
            if (!Objects.equals(row.get(1), topValue)) break;
            tiedAuthors.add(String.valueOf(row.get(0)));
        }
        boolean ascending = p.direction() == QuerySpec.Direction.ASC;
        if (albanian) {
            String scope = global ? "në bibliotekë" : "te librat e tu";
            if (tiedAuthors.size() > 1) {
                return SummaryFormatter.joinNames(tiedAuthors, true) + " kanë nga " + topValue + " libra secili " + scope + ".";
            }
            String verb = ascending ? " ka më pak libra " : " ka më shumë libra ";
            return tiedAuthors.get(0) + verb + scope + " (" + topValue + ").";
        }
        String where = global ? "in the whole library" : "in your library";
        if (tiedAuthors.size() > 1) {
            return SummaryFormatter.joinNames(tiedAuthors, false) + " are tied with " + topValue + " books each " + where + ".";
        }
        String verb = ascending ? " has the fewest books " : " has the most books ";
        return tiedAuthors.get(0) + verb + where + " (" + topValue + ").";
    }

    /**
     * DESC (default "most") reuses {@link SummaryFormatter#groupSummary} so "most popular genre"
     * names every tied genre too; that helper hardcodes "most"-style wording, so ASC ("least popular
     * genre") is narrated here instead, with the same tie handling.
     */
    private String popularGenreSentence(Table t, boolean global, boolean albanian, boolean ascending) {
        if (!ascending) {
            QuerySpec spec = new QuerySpec(Aggregate.GROUP_COUNT, null, QuerySpec.Filters.NONE, GroupBy.GENRE, null, null);
            return summaryFormatter.groupSummary(spec, global, albanian, t);
        }
        if (t.rows().isEmpty()) {
            return albanian
                ? (global ? "Nuk ka ende libra në bibliotekë." : "Nuk ke ende asnjë libër.")
                : (global ? "There are no books in the library yet." : "You don't have any books yet.");
        }
        Object topValue = t.rows().get(0).get(1);
        List<String> tiedGenres = new ArrayList<>();
        for (List<Object> row : t.rows()) {
            if (!Objects.equals(row.get(1), topValue)) break;
            tiedGenres.add(String.valueOf(row.get(0)));
        }
        long count = ((Number) topValue).longValue();
        if (albanian) {
            String scope = global ? "në bibliotekë" : "te librat e tu";
            if (tiedGenres.size() > 1) {
                return SummaryFormatter.joinNames(tiedGenres, true) + " kanë nga " + count
                    + " " + (count == 1 ? "libër" : "libra") + " secili " + scope + ".";
            }
            return tiedGenres.get(0) + " ka më pak libra " + scope + " (" + count + ").";
        }
        String where = global ? "in the whole library" : "in your library";
        if (tiedGenres.size() > 1) {
            return SummaryFormatter.joinNames(tiedGenres, false) + " are tied with " + count
                + " " + (count == 1 ? "book" : "books") + " each " + where + ".";
        }
        return tiedGenres.get(0) + " has the fewest books " + where + " (" + count + ").";
    }

    private String searchTitleSentence(Table t, Parsed p, boolean global, boolean albanian) {
        if (albanian) {
            String scope = global ? "në bibliotekë" : "te librat e tu";
            return t.rows().isEmpty()
                ? "Nuk u gjet asnjë libër me titull që përmban \"" + p.searchText() + "\" " + scope + "."
                : SummaryFormatter.pluralizeAl(t.rows().size(), "libër", "libra") + " me titull që përmban \""
                    + p.searchText() + "\" " + scope + ".";
        }
        String where = global ? "in the whole library" : "in your library";
        return t.rows().isEmpty()
            ? "No books with a title matching '" + p.searchText() + "' found " + where + "."
            : "Found " + SummaryFormatter.pluralize(t.rows().size(), "book") + " matching '" + p.searchText() + "' " + where + ".";
    }

    /** Short readable sentence describing how the question was interpreted. Part of the API contract:
     *  the frontend parses this for "genre="/"author="/"status=" to build follow-up chips, so its
     *  key=value shape must not change - it is never shown to the user. */
    private String understoodAs(Parsed p, boolean global) {
        boolean ascending = p.direction() == QuerySpec.Direction.ASC;
        String sentence = switch (p.intent()) {
            case MOST_BOOKS_OWNER -> ascending ? "Who owns the fewest books" : "Who owns the most books";
            case MOST_POPULAR_BOOK -> ascending ? "The least popular book(s)" : "The most popular book(s)";
            case MOST_POPULAR_GENRE -> ascending ? "The least popular genre" : "The most popular genre";
            case TOP_EXPENSIVE -> "Most expensive books";
            case CHEAPEST -> "Cheapest books";
            case LONGEST -> "Longest books by page count";
            case TOTAL_VALUE -> "Total value of books";
            case COUNT_BOOKS -> "How many books";
            case GENRE_BREAKDOWN -> "Books grouped by genre";
            case LIST_BOOKS -> "A list of books";
            case BOOKS_UNDER_PRICE -> "Books priced at or under " + p.price();
            case AVERAGE_PRICE -> "The average book price";
            case TOP_AUTHOR -> ascending ? "The author with the fewest books" : "The author with the most books";
            case RECENT_BOOKS -> "The most recently added books";
            case SEARCH_TITLE -> "Books with a title matching \"" + p.searchText() + "\"";
            case RECOMMEND -> "Book recommendations for you";
            case UNKNOWN -> "I could not understand that question";
        };
        if (p.intent() == Intent.UNKNOWN || p.intent() == Intent.RECOMMEND) return sentence;
        StringBuilder sb = new StringBuilder(sentence)
            .append(" (").append(global ? "library-wide" : "in your books").append(")");
        if (p.genre() != null) sb.append(", genre=").append(p.genre());
        if (p.author() != null) sb.append(", author=").append(p.author());
        if (p.status() != null) sb.append(", status=").append(p.status());
        if (p.limit() != null && p.intent() != Intent.BOOKS_UNDER_PRICE) sb.append(", limit=").append(p.limit());
        return sb.toString();
    }
}
