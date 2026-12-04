package com.fjonna.library.agent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fjonna.library.agent.AgentRepository.Sort;
import com.fjonna.library.agent.AgentRepository.Table;
import com.fjonna.library.agent.QueryParser.Parsed;
import com.fjonna.library.book.BookStatus;
import com.fjonna.library.recommendation.RecommendationItem;
import com.fjonna.library.recommendation.RecommendationService;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Empty-user (zero books) regression tests for AgentService's own sentence-building logic. */
class AgentServiceTest {

    private final QueryParser parser = mock(QueryParser.class);
    private final AgentRepository repo = mock(AgentRepository.class);
    private final RecommendationService recommendationService = mock(RecommendationService.class);
    private final AgentService service = new AgentService(parser, repo, recommendationService);
    private final UUID uid = UUID.randomUUID();

    private void stubParse(Intent intent) {
        stubParse(intent, QuerySpec.Direction.DESC);
    }

    private void stubParse(Intent intent, QuerySpec.Direction direction) {
        when(parser.parse(any(), any(), any()))
            .thenReturn(new Parsed(intent, null, null, null, null, null, null, direction));
        when(repo.genres(any())).thenReturn(List.of());
        when(repo.authors(any())).thenReturn(List.of());
    }

    private void stubParseWithStatus(Intent intent, BookStatus status) {
        when(parser.parse(any(), any(), any()))
            .thenReturn(new Parsed(intent, null, null, null, status, null, null, null));
        when(repo.genres(any())).thenReturn(List.of());
        when(repo.authors(any())).thenReturn(List.of());
    }

    @Test
    void averagePriceWithNoPricedBooksIsFriendlyNeverNull() {
        stubParse(Intent.AVERAGE_PRICE);
        when(repo.averagePrice(any()))
            .thenReturn(new Table(List.of("Average price", "Priced books"), List.of(List.of(BigDecimal.ZERO, 0L))));

        QueryResult result = service.answer(uid, false, "What is the average price of my books?");

        assertThat(result.summary()).doesNotContainIgnoringCase("null");
        assertThat(result.summary()).contains("You don't have any books with a price yet");
    }

    @Test
    void averagePriceWithPricedBooksStillWorks() {
        stubParse(Intent.AVERAGE_PRICE);
        when(repo.averagePrice(any()))
            .thenReturn(new Table(List.of("Average price", "Priced books"), List.of(List.of(new BigDecimal("12.50"), 2L))));

        QueryResult result = service.answer(uid, false, "What is the average price of my books?");

        assertThat(result.summary()).doesNotContainIgnoringCase("null");
        assertThat(result.summary()).contains("12.50").contains("2 priced books");
    }

    @Test
    void topAuthorWithNoBooksDoesNotThrowAndIsFriendly() {
        stubParse(Intent.TOP_AUTHOR);
        when(repo.topAuthor(any(), anyInt(), any())).thenReturn(new Table(List.of("Author", "Books"), List.of()));

        QueryResult result = service.answer(uid, false, "Which author has the most books?");

        assertThat(result.summary()).doesNotContainIgnoringCase("null");
        assertThat(result.summary()).contains("don't have any books");
    }

    @Test
    void topAuthorNamesBothAuthorsOnATieInEnglish() {
        stubParse(Intent.TOP_AUTHOR);
        when(repo.topAuthor(any(), anyInt(), any())).thenReturn(new Table(List.of("Author", "Books"),
            List.of(List.of("Frank Herbert", 3L), List.of("George Orwell", 3L))));

        QueryResult result = service.answer(uid, false, "Which author has the most books?");

        assertThat(result.summary()).isEqualTo("Frank Herbert and George Orwell are tied with 3 books each in your library.");
    }

    @Test
    void topAuthorNamesTiedAuthorsInAlbanian() {
        stubParse(Intent.TOP_AUTHOR);
        when(repo.topAuthor(any(), anyInt(), any())).thenReturn(new Table(List.of("Author", "Books"),
            List.of(List.of("Frank Herbert", 3L), List.of("George Orwell", 3L))));

        QueryResult result = service.answer(uid, false, "Cili autor ka më shumë libra?");

        assertThat(result.summary()).isEqualTo("Frank Herbert dhe George Orwell kanë nga 3 libra secili te librat e tu.");
    }

    @Test
    void topAuthorStillNamesOnlyTheWinnerWithNoTie() {
        stubParse(Intent.TOP_AUTHOR);
        when(repo.topAuthor(any(), anyInt(), any())).thenReturn(new Table(List.of("Author", "Books"),
            List.of(List.of("Frank Herbert", 5L), List.of("George Orwell", 2L))));

        QueryResult result = service.answer(uid, false, "Which author has the most books?");

        assertThat(result.summary()).isEqualTo("Frank Herbert has the most books in your library (5).");
    }

    @Test
    void mostPopularGenreNamesWinnerScopedToUsersOwnBooks() {
        stubParse(Intent.MOST_POPULAR_GENRE);
        when(repo.genreBreakdown(any(), any())).thenReturn(new Table(List.of("Genre", "Books"),
            List.of(List.of("Fantasy", 5L), List.of("Drama", 2L))));

        QueryResult result = service.answer(uid, false, "What is the most popular genre?");

        assertThat(result.summary()).isEqualTo("Fantasy has the most books (5) among 2 genres.");
    }

    @Test
    void mostPopularGenreNamesAllTiedGenresForAdminAcrossTheWholeLibrary() {
        stubParse(Intent.MOST_POPULAR_GENRE);
        when(repo.genreBreakdown(any(), any())).thenReturn(new Table(List.of("Genre", "Books"),
            List.of(List.of("Drama", 4L), List.of("Fantasy", 4L), List.of("Sci-Fi", 1L))));

        QueryResult result = service.answer(uid, true, "Which genre is most popular?");

        assertThat(result.summary()).isEqualTo("Drama and Fantasy are tied with 4 books each.");
    }

    @Test
    void mostPopularGenreInAlbanian() {
        stubParse(Intent.MOST_POPULAR_GENRE);
        when(repo.genreBreakdown(any(), any())).thenReturn(new Table(List.of("Genre", "Books"),
            List.of(List.of("Fantasy", 5L), List.of("Drama", 2L))));

        QueryResult result = service.answer(uid, false, "Cili është zhanri më i popullarizuar?");

        assertThat(result.summary()).isEqualTo("Fantasy ka më shumë libra (5) mes 2 zhanërve.");
    }

    @Test
    void countBooksWithCompletedStatusAndNoneYetReadsNaturallyInEnglish() {
        stubParseWithStatus(Intent.COUNT_BOOKS, BookStatus.COMPLETED);
        when(repo.count(any())).thenReturn(new Table(List.of("Books"), List.of(List.of(0L))));

        QueryResult result = service.answer(uid, false, "How many books have I completed?");

        assertThat(result.summary()).isEqualTo("You have 0 completed books.");
        assertThat(result.summary()).doesNotContain("Filters").doesNotContain("COMPLETED").doesNotContain("status=");
    }

    @Test
    void countBooksWithCompletedStatusAndNoneYetReadsNaturallyInAlbanian() {
        stubParseWithStatus(Intent.COUNT_BOOKS, BookStatus.COMPLETED);
        when(repo.count(any())).thenReturn(new Table(List.of("Books"), List.of(List.of(0L))));

        QueryResult result = service.answer(uid, false, "Sa libra kam përfunduar?");

        assertThat(result.summary()).isEqualTo("Nuk ke asnjë libër të përfunduar.");
    }

    // ==================================================================================
    // An admin's personal questions ("my", "kam", ...) are scoped to their own books, not
    // the whole library - see SpecParser#isPersonalQuestion / AgentService#answer.
    // ==================================================================================

    @Test
    void adminAskingHowManyBooksDoIHaveGetsOwnCountNotGlobal() {
        stubParse(Intent.COUNT_BOOKS);
        when(repo.count(any())).thenReturn(new Table(List.of("Books"), List.of(List.of(2L))));

        QueryResult result = service.answer(uid, true, "How many books do I have?");

        assertThat(result.summary()).isEqualTo("You have 2 books.");
        assertThat(result.summary()).doesNotContain("in the library");
    }

    @Test
    void adminAskingSaLibraKamGetsOwnCountInAlbanian() {
        stubParse(Intent.COUNT_BOOKS);
        when(repo.count(any())).thenReturn(new Table(List.of("Books"), List.of(List.of(2L))));

        QueryResult result = service.answer(uid, true, "Sa libra kam?");

        assertThat(result.summary()).isEqualTo("Ke 2 libra.");
        assertThat(result.summary()).doesNotContain("bibliotekë");
    }

    @Test
    void adminAskingHowManyBooksWithNoPersonalPronounStillGetsTheGlobalCount() {
        stubParse(Intent.COUNT_BOOKS);
        when(repo.count(any())).thenReturn(new Table(List.of("Books"), List.of(List.of(92L))));

        QueryResult result = service.answer(uid, true, "How many books are there?");

        assertThat(result.summary()).isEqualTo("There are 92 books in the library.");
    }

    @Test
    void adminAskingSaLibraJaneGlobalQuestionInAlbanianStillGetsTheGlobalCount() {
        stubParse(Intent.COUNT_BOOKS);
        when(repo.count(any())).thenReturn(new Table(List.of("Books"), List.of(List.of(92L))));

        QueryResult result = service.answer(uid, true, "Sa libra janë në bibliotekë?");

        assertThat(result.summary()).isEqualTo("Ka 92 libra në bibliotekë.");
    }

    @Test
    void normalUserAskingHowManyBooksDoIHaveIsUnchanged() {
        stubParse(Intent.COUNT_BOOKS);
        when(repo.count(any())).thenReturn(new Table(List.of("Books"), List.of(List.of(5L))));

        QueryResult result = service.answer(uid, false, "How many books do I have?");

        assertThat(result.summary()).isEqualTo("You have 5 books.");
    }

    @Test
    void adminPersonalPronounAlsoScopesARankedListQuestion() {
        stubParse(Intent.CHEAPEST);
        when(repo.books(any(), eq(false), eq(Sort.PRICE_ASC), anyInt()))
            .thenReturn(new Table(List.of("Title"), List.of(List.of("Dune"))));

        QueryResult result = service.answer(uid, true, "Show my cheapest 3 books");

        assertThat(result.summary()).isEqualTo("Your 1 cheapest book are shown below.");
    }

    @Test
    void adminOnlyQuestionStaysGlobalRegardlessOfPersonalDetection() {
        stubParse(Intent.MOST_BOOKS_OWNER);
        when(repo.topOwners(anyInt(), any()))
            .thenReturn(new Table(List.of("User", "Books"), List.of(List.of("alice", 5L))));

        QueryResult result = service.answer(uid, true, "Who owns the most books?");

        assertThat(result.suggestedQuestions()).isFalse();
        assertThat(result.summary()).isEqualTo("alice owns the most books (5).");
    }

    @Test
    void normalUserAskingAdminOnlyQuestionStillGetsTheRefusal() {
        stubParse(Intent.MOST_BOOKS_OWNER);

        QueryResult result = service.answer(uid, false, "Who owns the most books?");

        assertThat(result.suggestedQuestions()).isTrue();
        assertThat(result.summary()).contains("only admins can see that");
    }

    @Test
    void mostBooksOwnerNamesBothOwnersOnATieInEnglish() {
        stubParse(Intent.MOST_BOOKS_OWNER);
        when(repo.topOwners(anyInt(), any())).thenReturn(new Table(List.of("User", "Books"),
            List.of(List.of("fjofjo", 2L), List.of("xhesi", 2L))));

        QueryResult result = service.answer(uid, true, "Who owns the most books?");

        assertThat(result.summary()).isEqualTo("fjofjo and xhesi are tied with 2 books each.");
    }

    @Test
    void mostBooksOwnerNamesAllTiedOwnersOnATieOfThreeInAlbanian() {
        stubParse(Intent.MOST_BOOKS_OWNER);
        when(repo.topOwners(anyInt(), any())).thenReturn(new Table(List.of("User", "Books"),
            List.of(List.of("a", 2L), List.of("b", 2L), List.of("c", 2L))));

        QueryResult result = service.answer(uid, true, "Kush ka më shumë libra?");

        assertThat(result.summary()).isEqualTo("a, b dhe c kanë nga 2 libra secili.");
    }

    @Test
    void mostBooksOwnerStillNamesOnlyTheWinnerWithNoTie() {
        stubParse(Intent.MOST_BOOKS_OWNER);
        when(repo.topOwners(anyInt(), any())).thenReturn(new Table(List.of("User", "Books"),
            List.of(List.of("fjofjo", 5L), List.of("xhesi", 2L))));

        QueryResult result = service.answer(uid, true, "Who owns the most books?");

        assertThat(result.summary()).isEqualTo("fjofjo owns the most books (5).");
    }

    @Test
    void mostPopularBookNamesBothTitlesOnATieInEnglish() {
        stubParse(Intent.MOST_POPULAR_BOOK);
        when(repo.popularBooks(anyInt(), any())).thenReturn(new Table(List.of("Title", "Author", "Owners"),
            List.of(List.of("Dune", "Frank Herbert", 2L), List.of("1984", "George Orwell", 2L))));

        QueryResult result = service.answer(uid, true, "Which is the most popular book?");

        assertThat(result.summary()).isEqualTo("'Dune' and '1984' are tied, each owned by 2 users.");
    }

    @Test
    void mostPopularBookNamesTiedTitlesInAlbanian() {
        stubParse(Intent.MOST_POPULAR_BOOK);
        when(repo.popularBooks(anyInt(), any())).thenReturn(new Table(List.of("Title", "Author", "Owners"),
            List.of(List.of("Dune", "Frank Herbert", 2L), List.of("1984", "George Orwell", 2L))));

        QueryResult result = service.answer(uid, true, "Cili është libri më i popullarizuar?");

        assertThat(result.summary()).isEqualTo("'Dune' dhe '1984' zotërohen nga 2 përdorues secili.");
    }

    // ==================================================================================
    // Direction / polarity: an explicit "least"/"fewest"/"më pak" word must flip a ranking
    // intent to ascending order instead of silently answering the opposite ("most") - see
    // QueryParser.Parsed#direction and Vocabulary#ASCENDING_WORDS.
    // ==================================================================================

    @Test
    void mostBooksOwnerLeastPhrasingAsksTheRepositoryForAscendingOrderNotDescending() {
        stubParse(Intent.MOST_BOOKS_OWNER, QuerySpec.Direction.ASC);
        when(repo.topOwners(anyInt(), eq(QuerySpec.Direction.ASC)))
            .thenReturn(new Table(List.of("User", "Books"), List.of(List.of("dave", 0L))));

        QueryResult result = service.answer(uid, true, "Who has the least books?");

        verify(repo).topOwners(anyInt(), eq(QuerySpec.Direction.ASC));
        assertThat(result.summary()).isEqualTo("dave owns the fewest books (0).");
    }

    @Test
    void mostBooksOwnerFewestPhrasingIsTreatedTheSameAsLeast() {
        stubParse(Intent.MOST_BOOKS_OWNER, QuerySpec.Direction.ASC);
        when(repo.topOwners(anyInt(), eq(QuerySpec.Direction.ASC)))
            .thenReturn(new Table(List.of("User", "Books"), List.of(List.of("dave", 0L))));

        QueryResult result = service.answer(uid, true, "Who owns the fewest books?");

        assertThat(result.summary()).isEqualTo("dave owns the fewest books (0).");
    }

    /** Tie handling for "least" must name every tied owner, same as for "most" - including a tie at zero books. */
    @Test
    void mostBooksOwnerLeastPhrasingNamesAllTiedOwnersAtZeroBooks() {
        stubParse(Intent.MOST_BOOKS_OWNER, QuerySpec.Direction.ASC);
        when(repo.topOwners(anyInt(), eq(QuerySpec.Direction.ASC))).thenReturn(new Table(List.of("User", "Books"),
            List.of(List.of("alice", 0L), List.of("bob", 0L))));

        QueryResult result = service.answer(uid, true, "Who has the least books?");

        assertThat(result.summary()).isEqualTo("alice and bob are tied with 0 books each.");
    }

    @Test
    void mostBooksOwnerLeastPhrasingInAlbanianNamesTiedOwners() {
        stubParse(Intent.MOST_BOOKS_OWNER, QuerySpec.Direction.ASC);
        when(repo.topOwners(anyInt(), eq(QuerySpec.Direction.ASC))).thenReturn(new Table(List.of("User", "Books"),
            List.of(List.of("alice", 1L), List.of("bob", 1L))));

        QueryResult result = service.answer(uid, true, "Kush ka më pak libra?");

        assertThat(result.summary()).isEqualTo("alice dhe bob kanë nga 1 libër secili.");
    }

    @Test
    void normalUserAskingWhoHasTheLeastBooksStillGetsTheRefusal() {
        stubParse(Intent.MOST_BOOKS_OWNER, QuerySpec.Direction.ASC);

        QueryResult result = service.answer(uid, false, "Who has the least books?");

        assertThat(result.suggestedQuestions()).isTrue();
        assertThat(result.summary()).contains("only admins can see that");
    }

    @Test
    void topAuthorFewestPhrasingNamesOnlyTheWinner() {
        stubParse(Intent.TOP_AUTHOR, QuerySpec.Direction.ASC);
        when(repo.topAuthor(any(), anyInt(), eq(QuerySpec.Direction.ASC))).thenReturn(new Table(List.of("Author", "Books"),
            List.of(List.of("George Orwell", 2L), List.of("Frank Herbert", 5L))));

        QueryResult result = service.answer(uid, false, "Which author has the fewest books?");

        assertThat(result.summary()).isEqualTo("George Orwell has the fewest books in your library (2).");
    }

    @Test
    void leastPopularGenreNamesTheWinnerAscendingInsteadOfDescending() {
        stubParse(Intent.MOST_POPULAR_GENRE, QuerySpec.Direction.ASC);
        when(repo.genreBreakdown(any(), eq(QuerySpec.Direction.ASC))).thenReturn(new Table(List.of("Genre", "Books"),
            List.of(List.of("Sci-Fi", 1L), List.of("Drama", 4L))));

        QueryResult result = service.answer(uid, true, "Which genre is least popular?");

        assertThat(result.summary()).isEqualTo("Sci-Fi has the fewest books in the whole library (1).");
    }

    @Test
    void mostPopularBookLeastPhrasingNamesTheWinnerAscending() {
        stubParse(Intent.MOST_POPULAR_BOOK, QuerySpec.Direction.ASC);
        when(repo.popularBooks(anyInt(), eq(QuerySpec.Direction.ASC))).thenReturn(new Table(List.of("Title", "Author", "Owners"),
            List.of(List.of("Dune", "Frank Herbert", 1L), List.of("1984", "George Orwell", 2L))));

        QueryResult result = service.answer(uid, true, "Which book is least popular?");

        assertThat(result.summary()).isEqualTo("The least popular book is 'Dune' by Frank Herbert, owned by 1 user(s).");
    }

    /**
     * "Which user has spent the least money" has no dedicated Intent - it reaches the generic engine
     * (see AgentService#handleUnknown), which always sorts a per-user scalar ranking DESC and
     * narrates it with hardcoded "most" wording (SummaryFormatter#groupSummary). Flipping just the SQL
     * order there would silently answer the opposite of what was asked, so this declines instead of
     * guessing - see requirement 3 in the bug report: a direction word must never be dropped silently.
     */
    @Test
    void perUserScalarRankingWithAnAscendingWordDeclinesInsteadOfAnsweringTheOppositeOfWhatWasAsked() {
        stubUnknownWithSpec(new QuerySpec(Aggregate.SUM, Field.PRICE, QuerySpec.Filters.NONE, GroupBy.USER, null, null));

        QueryResult result = service.answer(uid, true, "Which user has spent the least money?");

        assertThat(result.suggestedQuestions()).isTrue();
        assertThat(result.summary()).isEqualTo("Try one of these questions.");
    }

    @Test
    void topExpensiveBooksAreShownBelowInsteadOfNarratingOneRow() {
        stubParse(Intent.TOP_EXPENSIVE);
        when(repo.books(any(), eq(false), eq(Sort.PRICE_DESC), anyInt()))
            .thenReturn(new Table(List.of("Title"), List.of(List.of("Dune"), List.of("Foo"))));

        QueryResult result = service.answer(uid, false, "Show the five most expensive books");

        assertThat(result.summary()).isEqualTo("Your 2 most expensive books are shown below.");
    }

    /** The legacy parser cannot express "sum of pages per user" as an Intent, so it reports UNKNOWN. */
    private void stubUnknownWithSpec(QuerySpec spec) {
        when(parser.parse(any(), any(), any()))
            .thenReturn(new Parsed(Intent.UNKNOWN, null, null, null, null, null, null, null));
        when(parser.toSpec(any(), any(), any())).thenReturn(spec);
        when(repo.genres(any())).thenReturn(List.of());
        when(repo.authors(any())).thenReturn(List.of());
    }

    @Test
    void groupByUserQuestionIsAdminOnlyForRegularUsers() {
        stubUnknownWithSpec(new QuerySpec(Aggregate.SUM, Field.PAGES, QuerySpec.Filters.NONE, GroupBy.USER, null, null));

        QueryResult result = service.answer(uid, false, "Which user has the most pages?");

        assertThat(result.suggestedQuestions()).isTrue();
        assertThat(result.summary()).contains("only admins can see that");
    }

    @Test
    void groupByUserQuestionRunsGenericEngineForAdmin() {
        stubUnknownWithSpec(new QuerySpec(Aggregate.SUM, Field.PAGES, QuerySpec.Filters.NONE, GroupBy.USER, null, null));
        when(repo.run(any())).thenReturn(new Table(List.of("User", "Pages"), List.of(List.of("alice", 900L))));

        QueryResult result = service.answer(uid, true, "Which user has the most pages?");

        assertThat(result.suggestedQuestions()).isFalse();
        assertThat(result.summary()).contains("alice");
    }

    @Test
    void sumOfPagesQuestionRunsGenericEngineForRegularUser() {
        stubUnknownWithSpec(new QuerySpec(Aggregate.SUM, Field.PAGES, QuerySpec.Filters.NONE, null, null, null));
        when(repo.run(any())).thenReturn(new Table(List.of("Value", "Count"), List.of(List.of(3450L, 12L))));

        QueryResult result = service.answer(uid, false, "How many pages do all my books have together?");

        assertThat(result.suggestedQuestions()).isFalse();
        assertThat(result.summary()).doesNotContainIgnoringCase("null");
        assertThat(result.summary()).contains("3,450").contains("12 books");
    }

    /**
     * A typo'd-but-close question never auto-executes a guessed interpretation (the deterministic
     * parser already failed here, by construction of this test) - it always offers two options, with
     * the closest match first.
     */
    @Test
    void unknownQuestionCloseToAnExampleOffersItAsTheFirstOfTwoOptions() {
        stubUnknownWithSpec(new QuerySpec(Aggregate.LIST, null, QuerySpec.Filters.NONE, null, null, null));

        QueryResult result = service.answer(uid, false, "Show the five most expnsive books");

        assertThat(result.suggestedQuestions()).isTrue();
        assertThat(result.summary()).startsWith("Did you mean: \"Show the five most expensive books\" or \"");
        assertThat(result.rows()).hasSize(2);
        assertThat(result.rows().get(0).get(0)).isEqualTo("Show the five most expensive books");
    }

    @Test
    void ambiguousQuestionMatchingTwoIntentsOffersBothAsOptions() {
        stubUnknownWithSpec(new QuerySpec(Aggregate.LIST, null, QuerySpec.Filters.NONE, null, null, null));

        // Mentions both "cheapest" and "expensive" cues strongly enough to tie two examples.
        QueryResult result = service.answer(uid, false, "Show my cheapest and most expensive books");

        assertThat(result.suggestedQuestions()).isTrue();
        assertThat(result.summary()).contains("\"Show the five most expensive books\"")
            .contains("\"Show my cheapest 3 books\"");
    }

    @Test
    void trulyUnrelatedQuestionFallsBackToGenericExamples() {
        stubUnknownWithSpec(new QuerySpec(Aggregate.LIST, null, QuerySpec.Filters.NONE, null, null, null));

        QueryResult result = service.answer(uid, false, "What is the weather today?");

        assertThat(result.suggestedQuestions()).isTrue();
        assertThat(result.summary()).isEqualTo("Try one of these questions.");
    }

    @Test
    void gibberishQuestionFallsBackToNotUnderstood() {
        stubUnknownWithSpec(new QuerySpec(Aggregate.LIST, null, QuerySpec.Filters.NONE, null, null, null));

        QueryResult result = service.answer(uid, false, "asdkj qwop zzxc blargh");

        assertThat(result.suggestedQuestions()).isTrue();
        assertThat(result.summary()).isEqualTo("Try one of these questions.");
        assertThat(result.rows()).hasSize(3);
    }

    @Test
    void trulyUnrelatedQuestionInAlbanianFallsBackToAlbanianExamplesOnly() {
        stubUnknownWithSpec(new QuerySpec(Aggregate.LIST, null, QuerySpec.Filters.NONE, null, null, null));

        QueryResult result = service.answer(uid, false, "Si është moti sot?");

        assertThat(result.suggestedQuestions()).isTrue();
        assertThat(result.summary()).isEqualTo("Provo një nga këto pyetje.");
        assertThat(result.rows()).isNotEmpty();
        assertThat(result.rows()).allSatisfy(row -> assertThat(Vocabulary.isAlbanian((String) row.get(0))).isTrue());
    }

    /** Problem 1 regression: "list me only the authors" must project to the Author column, not dump every book. */
    @Test
    void authorProjectionQuestionReturnsOnlyTheAuthorColumn() {
        stubUnknownWithSpec(new QuerySpec(Aggregate.LIST, Field.AUTHOR, QuerySpec.Filters.NONE, null, null, null));
        when(repo.run(any())).thenReturn(new Table(List.of("Author"),
            List.of(List.of("Frank Herbert"), List.of("George Orwell"))));

        QueryResult result = service.answer(uid, false, "List me only the authors");

        assertThat(result.suggestedQuestions()).isFalse();
        assertThat(result.columns()).isEqualTo(List.of("Author"));
        assertThat(result.summary()).isEqualTo("2 authors in your library are shown below.");
        assertThat(result.summary()).doesNotContain("Price").doesNotContain("Genre");
    }

    // ==================================================================================
    // RECOMMEND: delegates to RecommendationService for the asking user's own history -
    // never admin-global, even when the asker is an admin.
    // ==================================================================================

    @Test
    void recommendQuestionReturnsRecommendationServiceResults() {
        stubParse(Intent.RECOMMEND);
        when(recommendationService.recommend(uid)).thenReturn(List.of(
            new RecommendationItem("Dune", "Frank Herbert", "Sci-Fi", "Because you read a lot of Sci-Fi"),
            new RecommendationItem("Mistborn", "Brandon Sanderson", "Fantasy", "Popular in the library")));

        QueryResult result = service.answer(uid, false, "Recommend me a book");

        assertThat(result.columns()).isEqualTo(List.of("Title", "Author", "Genre"));
        assertThat(result.rows()).containsExactly(
            List.of("Dune", "Frank Herbert", "Sci-Fi"),
            List.of("Mistborn", "Brandon Sanderson", "Fantasy"));
        assertThat(result.summary()).contains("Recommended");
        assertThat(result.suggestedQuestions()).isFalse();
    }

    @Test
    void recommendQuestionInAlbanianUsesAlbanianWording() {
        stubParse(Intent.RECOMMEND);
        when(recommendationService.recommend(uid)).thenReturn(List.of(
            new RecommendationItem("Dune", "Frank Herbert", "Sci-Fi", "Popular in the library")));

        QueryResult result = service.answer(uid, false, "Çfarë të lexoj tani?");

        assertThat(result.rows()).containsExactly(List.of("Dune", "Frank Herbert", "Sci-Fi"));
        assertThat(result.summary()).contains("pëlqejnë");
    }

    @Test
    void recommendQuestionWithNoRecommendationsRepliesPolitelyAndPointsToRecommendedPage() {
        stubParse(Intent.RECOMMEND);
        when(recommendationService.recommend(uid)).thenReturn(List.of());

        QueryResult result = service.answer(uid, false, "What should I read next?");

        assertThat(result.rows()).isEmpty();
        assertThat(result.summary()).contains("Recommended");
        assertThat(result.summary()).doesNotContainIgnoringCase("null");
    }

    @Test
    void recommendQuestionUsesTheAskingUserEvenWhenTheyAreAnAdmin() {
        stubParse(Intent.RECOMMEND);
        when(recommendationService.recommend(uid)).thenReturn(List.of());

        service.answer(uid, true, "Suggest a book for me");

        verify(recommendationService).recommend(uid);
    }
}
