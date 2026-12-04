package com.fjonna.library.agent;

import static org.assertj.core.api.Assertions.assertThat;

import com.fjonna.library.book.BookStatus;
import java.util.List;
import org.junit.jupiter.api.Test;

class QueryParserTest {

    private final QueryParser parser = new QueryParser();
    private final List<String> genres = List.of("sci-fi", "history");
    private final List<String> authors = List.of("frank herbert");

    private QueryParser.Parsed parse(String q) {
        return parser.parse(q, genres, authors);
    }

    @Test
    void ownerOfMostBooks() {
        assertThat(parse("Who owns the most books?").intent()).isEqualTo(Intent.MOST_BOOKS_OWNER);
    }

    @Test
    void mostPopularBook() {
        assertThat(parse("Which is the most popular book?").intent()).isEqualTo(Intent.MOST_POPULAR_BOOK);
    }

    @Test
    void mostPopularGenreEnglishIsNotMisroutedToMostPopularBook() {
        assertThat(parse("What is the most popular genre?").intent()).isEqualTo(Intent.MOST_POPULAR_GENRE);
    }

    @Test
    void mostCommonGenreEnglish() {
        assertThat(parse("What's the most common genre in my library?").intent()).isEqualTo(Intent.MOST_POPULAR_GENRE);
    }

    @Test
    void mostPopularGenreAlbanian() {
        assertThat(parse("Cili është zhanri më i popullarizuar?").intent()).isEqualTo(Intent.MOST_POPULAR_GENRE);
    }

    @Test
    void whichGenreHasTheMostBooksAlbanian() {
        assertThat(parse("Cili zhanër ka më shumë libra?").intent()).isEqualTo(Intent.MOST_POPULAR_GENRE);
    }

    @Test
    void plainGenreBreakdownIsNotMisroutedToMostPopularGenre() {
        assertThat(parse("How many books per genre?").intent()).isEqualTo(Intent.GENRE_BREAKDOWN);
    }

    @Test
    void fiveMostExpensive() {
        QueryParser.Parsed p = parse("Show the five most expensive books");
        assertThat(p.intent()).isEqualTo(Intent.TOP_EXPENSIVE);
        assertThat(p.limit()).isEqualTo(5);
    }

    @Test
    void cheapestWithDigit() {
        QueryParser.Parsed p = parse("cheapest 3 books");
        assertThat(p.intent()).isEqualTo(Intent.CHEAPEST);
        assertThat(p.limit()).isEqualTo(3);
    }

    @Test
    void genreFilter() {
        QueryParser.Parsed p = parse("show my sci-fi books");
        assertThat(p.intent()).isEqualTo(Intent.LIST_BOOKS);
        assertThat(p.genre()).isEqualTo("sci-fi");
    }

    @Test
    void authorFilter() {
        assertThat(parse("books by Frank Herbert").author()).isEqualTo("frank herbert");
    }

    @Test
    void countWithStatus() {
        QueryParser.Parsed p = parse("How many books have I completed?");
        assertThat(p.intent()).isEqualTo(Intent.COUNT_BOOKS);
        assertThat(p.status()).isEqualTo(BookStatus.COMPLETED);
    }

    @Test
    void unknownQuestion() {
        assertThat(parse("what is the weather").intent()).isEqualTo(Intent.UNKNOWN);
    }

    @Test
    void booksUnderPriceEnglish() {
        QueryParser.Parsed p = parse("Show books under $20");
        assertThat(p.intent()).isEqualTo(Intent.BOOKS_UNDER_PRICE);
        assertThat(p.price()).isEqualByComparingTo("20");
    }

    @Test
    void booksUnderPriceAlbanian() {
        QueryParser.Parsed p = parse("Libra nën 15 euro");
        assertThat(p.intent()).isEqualTo(Intent.BOOKS_UNDER_PRICE);
        assertThat(p.price()).isEqualByComparingTo("15");
    }

    @Test
    void averagePriceEnglish() {
        assertThat(parse("What is the average price of my books?").intent()).isEqualTo(Intent.AVERAGE_PRICE);
    }

    @Test
    void averagePriceAlbanian() {
        assertThat(parse("Sa është çmimi mesatar i librave?").intent()).isEqualTo(Intent.AVERAGE_PRICE);
    }

    @Test
    void topAuthorEnglish() {
        assertThat(parse("Which author has the most books?").intent()).isEqualTo(Intent.TOP_AUTHOR);
    }

    @Test
    void topAuthorAlbanian() {
        assertThat(parse("Cili autor ka më shumë libra?").intent()).isEqualTo(Intent.TOP_AUTHOR);
    }

    @Test
    void recentBooksEnglish() {
        assertThat(parse("Show my most recent books").intent()).isEqualTo(Intent.RECENT_BOOKS);
    }

    @Test
    void recentBooksAlbanian() {
        assertThat(parse("Librat më të fundit").intent()).isEqualTo(Intent.RECENT_BOOKS);
    }

    @Test
    void searchTitleEnglish() {
        QueryParser.Parsed p = parse("Find the book titled Dune");
        assertThat(p.intent()).isEqualTo(Intent.SEARCH_TITLE);
        assertThat(p.searchText()).isEqualTo("dune");
    }

    @Test
    void searchTitleAlbanian() {
        QueryParser.Parsed p = parse("Kërko librin me titullin Dune");
        assertThat(p.intent()).isEqualTo(Intent.SEARCH_TITLE);
        assertThat(p.searchText()).isEqualTo("dune");
    }

    @Test
    void ownerOfMostBooksAlbanian() {
        assertThat(parse("Kush ka më shumë libra?").intent()).isEqualTo(Intent.MOST_BOOKS_OWNER);
    }

    @Test
    void cheapestAlbanian() {
        assertThat(parse("Cilat janë librat më të lirë?").intent()).isEqualTo(Intent.CHEAPEST);
    }

    @Test
    void mostExpensiveAlbanian() {
        assertThat(parse("Cilat janë librat më të shtrenjtë?").intent()).isEqualTo(Intent.TOP_EXPENSIVE);
    }

    @Test
    void countBooksAlbanian() {
        assertThat(parse("Sa libra kam?").intent()).isEqualTo(Intent.COUNT_BOOKS);
    }

    // ---- column projection: no legacy Intent, routed to the generic engine ----------------------

    @Test
    void listOnlyAuthorsHasNoLegacyIntentAndIsHandledByTheGenericEngine() {
        assertThat(parse("List me only the authors").intent()).isEqualTo(Intent.UNKNOWN);
    }

    @Test
    void listOnlyGenresAlbanianHasNoLegacyIntent() {
        assertThat(parse("Zhanret").intent()).isEqualTo(Intent.UNKNOWN);
    }

    // ---- regression: an incidental "book"/"list" word must not silently fall back to LIST_BOOKS --

    /**
     * This used to fall through to UNKNOWN (an incidental "book" word must not silently trigger
     * LIST_BOOKS). It is now recognized as a genuine recommendation request - see the RECOMMEND
     * section below.
     */
    @Test
    void incidentalBookWordDoesNotTriggerListBooks() {
        assertThat(parse("Do you have any good book recommendations?").intent()).isEqualTo(Intent.RECOMMEND);
    }

    @Test
    void incidentalBookWordDoesNotTriggerListBooksAlbanian() {
        assertThat(parse("A ka ndonjë libër interesant për fëmijë?").intent()).isEqualTo(Intent.UNKNOWN);
    }

    @Test
    void explicitShowMyBooksStillReturnsListBooks() {
        assertThat(parse("Show my books").intent()).isEqualTo(Intent.LIST_BOOKS);
    }

    @Test
    void explicitShowMyBooksStillReturnsListBooksAlbanian() {
        assertThat(parse("Trego librat e mi").intent()).isEqualTo(Intent.LIST_BOOKS);
    }

    // ================================================================================================
    // Loose language: keyword-based scoring (ignoring filler words), prefix/stem-tolerant inflections,
    // and typo tolerance (see Vocabulary/EditDistance). 3+ English and 3+ Albanian loose variants per
    // intent below, on top of the exact-phrase tests above.
    // ================================================================================================

    // ---- TOP_EXPENSIVE -----------------------------------------------------------------------------

    @Test
    void topExpensiveLooseEnglishWithFillerBetweenPhraseWords() {
        assertThat(parse("Can you show me the most really expensive books please").intent())
            .isEqualTo(Intent.TOP_EXPENSIVE);
    }

    @Test
    void topExpensiveLooseEnglishSynonym() {
        assertThat(parse("Please tell me about the costly books in my library").intent())
            .isEqualTo(Intent.TOP_EXPENSIVE);
    }

    @Test
    void topExpensiveLooseEnglishTypo() {
        assertThat(parse("Show the most expnsive books").intent()).isEqualTo(Intent.TOP_EXPENSIVE);
    }

    @Test
    void topExpensiveLooseAlbanianWithLeadingFiller() {
        assertThat(parse("Ju lutem, më trego librat më të shtrenjtë").intent()).isEqualTo(Intent.TOP_EXPENSIVE);
    }

    @Test
    void topExpensiveLooseAlbanianTypo() {
        assertThat(parse("Cilat jane librat me shtrenjt").intent()).isEqualTo(Intent.TOP_EXPENSIVE);
    }

    @Test
    void topExpensiveLooseAlbanianInflectedForm() {
        assertThat(parse("Sa ka kushtu libri me i shtrenjti").intent()).isEqualTo(Intent.TOP_EXPENSIVE);
    }

    // ---- CHEAPEST -----------------------------------------------------------------------------------

    @Test
    void cheapestLooseEnglishSynonym() {
        assertThat(parse("Show me the most affordable books please").intent()).isEqualTo(Intent.CHEAPEST);
    }

    @Test
    void cheapestLooseEnglishBudgetSynonym() {
        assertThat(parse("What are the budget books in my collection").intent()).isEqualTo(Intent.CHEAPEST);
    }

    @Test
    void cheapestLooseEnglishTypo() {
        assertThat(parse("Show my cheepest books").intent()).isEqualTo(Intent.CHEAPEST);
    }

    @Test
    void cheapestLooseAlbanianWithFiller() {
        assertThat(parse("Ju lutem cilat jane librat me te lira").intent()).isEqualTo(Intent.CHEAPEST);
    }

    @Test
    void cheapestLooseAlbanianEconomicalSynonym() {
        assertThat(parse("Cilat jane librat ekonomik qe kam").intent()).isEqualTo(Intent.CHEAPEST);
    }

    @Test
    void cheapestLooseAlbanianTypo() {
        assertThat(parse("Cili eshte libri me i lir").intent()).isEqualTo(Intent.CHEAPEST);
    }

    // ---- LONGEST ------------------------------------------------------------------------------------

    @Test
    void longestLooseEnglishWithFiller() {
        assertThat(parse("Can you please tell me my longest books").intent()).isEqualTo(Intent.LONGEST);
    }

    @Test
    void longestLooseEnglishSynonym() {
        assertThat(parse("Show me the biggest books in my library").intent()).isEqualTo(Intent.LONGEST);
    }

    @Test
    void longestLooseEnglishTypo() {
        assertThat(parse("Show my longst books").intent()).isEqualTo(Intent.LONGEST);
    }

    @Test
    void longestLooseAlbanianWithFiller() {
        assertThat(parse("Librat e mi jane me e gjate").intent()).isEqualTo(Intent.LONGEST);
    }

    @Test
    void longestLooseAlbanianPagesPhrase() {
        assertThat(parse("Cilat jane librat me me shume faqe").intent()).isEqualTo(Intent.LONGEST);
    }

    @Test
    void longestLooseAlbanianTypo() {
        assertThat(parse("Libri im me i gjat").intent()).isEqualTo(Intent.LONGEST);
    }

    // ---- RECENT_BOOKS -------------------------------------------------------------------------------

    @Test
    void recentLooseEnglishSynonym() {
        assertThat(parse("Show me the freshest books I have added").intent()).isEqualTo(Intent.RECENT_BOOKS);
    }

    @Test
    void recentLooseEnglishJustAdded() {
        assertThat(parse("What books have I just added recently").intent()).isEqualTo(Intent.RECENT_BOOKS);
    }

    @Test
    void recentLooseEnglishTypo() {
        assertThat(parse("Show my most recnt books").intent()).isEqualTo(Intent.RECENT_BOOKS);
    }

    @Test
    void recentLooseAlbanianWithFiller() {
        assertThat(parse("Ju lutem librat e mia me te fundit").intent()).isEqualTo(Intent.RECENT_BOOKS);
    }

    @Test
    void recentLooseAlbanianJustAdded() {
        assertThat(parse("Cilat libra kam shtuar se fundmi").intent()).isEqualTo(Intent.RECENT_BOOKS);
    }

    @Test
    void recentLooseAlbanianTypo() {
        assertThat(parse("Librat e fundi te mi").intent()).isEqualTo(Intent.RECENT_BOOKS);
    }

    // ---- COUNT_BOOKS --------------------------------------------------------------------------------

    @Test
    void countLooseEnglishWithFiller() {
        assertThat(parse("Could you please tell me how many books I have").intent()).isEqualTo(Intent.COUNT_BOOKS);
    }

    @Test
    void countLooseEnglishQuantitySynonym() {
        assertThat(parse("What is the quantity of books I own").intent()).isEqualTo(Intent.COUNT_BOOKS);
    }

    @Test
    void countLooseEnglishTypo() {
        assertThat(parse("How manny books do i have").intent()).isEqualTo(Intent.COUNT_BOOKS);
    }

    @Test
    void countLooseAlbanianWithFiller() {
        assertThat(parse("Ju lutem sa libra kam une").intent()).isEqualTo(Intent.COUNT_BOOKS);
    }

    @Test
    void countLooseAlbanianQuantitySynonym() {
        assertThat(parse("Cila eshte sasia e librave te mi").intent()).isEqualTo(Intent.COUNT_BOOKS);
    }

    @Test
    void countLooseAlbanianTypo() {
        assertThat(parse("Sa lirba kam").intent()).isEqualTo(Intent.COUNT_BOOKS);
    }

    // ---- TOP_AUTHOR (inflected Albanian/English forms: autor/autori/autorët, author/authors) -------

    @Test
    void topAuthorLooseEnglishPlural() {
        assertThat(parse("Which of the authors has the most books").intent()).isEqualTo(Intent.TOP_AUTHOR);
    }

    @Test
    void topAuthorLooseEnglishWithFiller() {
        assertThat(parse("Could you tell me which author has the most books please").intent())
            .isEqualTo(Intent.TOP_AUTHOR);
    }

    @Test
    void topAuthorLooseEnglishTypo() {
        assertThat(parse("Which athor has the most books").intent()).isEqualTo(Intent.TOP_AUTHOR);
    }

    @Test
    void topAuthorLooseAlbanianDefiniteForm() {
        assertThat(parse("Cili autori ka me shume libra").intent()).isEqualTo(Intent.TOP_AUTHOR);
    }

    @Test
    void topAuthorLooseAlbanianPluralDefiniteForm() {
        assertThat(parse("Cili nga autoret ka me shume libra").intent()).isEqualTo(Intent.TOP_AUTHOR);
    }

    @Test
    void topAuthorLooseAlbanianWithFiller() {
        assertThat(parse("Ju lutem cili autor ka me shume libra").intent()).isEqualTo(Intent.TOP_AUTHOR);
    }

    // ---- GENRE_BREAKDOWN ----------------------------------------------------------------------------

    @Test
    void genreBreakdownLooseEnglishWithFiller() {
        assertThat(parse("Could you please tell me how many books I have per genre").intent())
            .isEqualTo(Intent.GENRE_BREAKDOWN);
    }

    @Test
    void genreBreakdownLooseEnglishBreakdownSynonym() {
        assertThat(parse("What is the genre breakdown of my books").intent()).isEqualTo(Intent.GENRE_BREAKDOWN);
    }

    @Test
    void genreBreakdownLooseEnglishTypo() {
        assertThat(parse("How many books per genr do i have").intent()).isEqualTo(Intent.GENRE_BREAKDOWN);
    }

    @Test
    void genreBreakdownLooseAlbanianWithFiller() {
        assertThat(parse("Ju lutem sa libra kam sipas gjinise").intent()).isEqualTo(Intent.GENRE_BREAKDOWN);
    }

    @Test
    void genreBreakdownLooseAlbanianPerGenrePhrase() {
        assertThat(parse("Sa libra kam per gjini").intent()).isEqualTo(Intent.GENRE_BREAKDOWN);
    }

    @Test
    void genreBreakdownLooseAlbanianInflectedForm() {
        assertThat(parse("Cilat jane gjinite e librave te mi").intent()).isEqualTo(Intent.GENRE_BREAKDOWN);
    }

    // ---- MOST_BOOKS_OWNER (admin-only ranking; see AdminAuthorization tests for the scoping guard) --

    @Test
    void mostBooksOwnerLooseEnglishWithFiller() {
        assertThat(parse("Could you please tell me who owns the most books").intent())
            .isEqualTo(Intent.MOST_BOOKS_OWNER);
    }

    @Test
    void mostBooksOwnerLooseEnglishWhoHasVariant() {
        assertThat(parse("Which user has the most books in the library").intent())
            .isEqualTo(Intent.MOST_BOOKS_OWNER);
    }

    @Test
    void mostBooksOwnerLooseEnglishTypo() {
        assertThat(parse("Who ows the most books").intent()).isEqualTo(Intent.MOST_BOOKS_OWNER);
    }

    @Test
    void mostBooksOwnerLooseAlbanianWithFiller() {
        assertThat(parse("Ju lutem kush ka me shume libra").intent()).isEqualTo(Intent.MOST_BOOKS_OWNER);
    }

    @Test
    void mostBooksOwnerLooseAlbanianWhichMemberVariant() {
        assertThat(parse("Cili anetar ka me shume libra").intent()).isEqualTo(Intent.MOST_BOOKS_OWNER);
    }

    @Test
    void mostBooksOwnerLooseAlbanianEachUserVariant() {
        assertThat(parse("Secili perdorues sa libra ka").intent()).isEqualTo(Intent.MOST_BOOKS_OWNER);
    }

    // ---- partial / stemmed single words (prefix matching) -------------------------------------------

    @Test
    void partialWordAuthorPluralEnglishStillResolvesGroupByAuthor() {
        assertThat(parse("How many books per authors").intent()).isEqualTo(Intent.TOP_AUTHOR);
    }

    @Test
    void partialWordTitujtAlbanianResolvesToTitleProjection() {
        assertThat(parse("Dua vetem titujt").intent()).isEqualTo(Intent.UNKNOWN);
    }

    // ---- ambiguous question: two plausible readings, left to AgentService's "did you mean" ---------

    @Test
    void ambiguousQuestionMentioningTwoSuperlativesIsStillParsedAsOneSpecForTheGenericEngine() {
        // Both "cheapest" and "longest" cues are present; the deterministic parser picks the first
        // rule that matches (documented, pre-existing ordering) rather than silently guessing - the
        // "did you mean" disambiguation for a genuinely unresolved case lives in AgentService, see
        // AgentServiceTest#ambiguousQuestionMatchingTwoIntentsOffersBothAsOptions.
        Intent intent = parse("Show my cheapest and longest books").intent();
        assertThat(intent).isIn(Intent.CHEAPEST, Intent.LONGEST);
    }

    // ---- RECOMMEND ------------------------------------------------------------------------------

    @Test
    void recommendPlainEnglish() {
        assertThat(parse("Recommend me a book").intent()).isEqualTo(Intent.RECOMMEND);
    }

    @Test
    void recommendWhatShouldIReadEnglish() {
        assertThat(parse("What should I read next?").intent()).isEqualTo(Intent.RECOMMEND);
    }

    @Test
    void recommendSuggestSynonymEnglish() {
        assertThat(parse("Can you suggest a good book for me").intent()).isEqualTo(Intent.RECOMMEND);
    }

    @Test
    void recommendTypoEnglish() {
        assertThat(parse("Recomend me a book to read").intent()).isEqualTo(Intent.RECOMMEND);
    }

    @Test
    void recommendMeRekomandoAlbanian() {
        assertThat(parse("Më rekomando një libër").intent()).isEqualTo(Intent.RECOMMEND);
    }

    @Test
    void recommendMeSugjeroAlbanian() {
        assertThat(parse("Më sugjero një libër për të lexuar").intent()).isEqualTo(Intent.RECOMMEND);
    }

    @Test
    void recommendCfareTeLexojAlbanian() {
        assertThat(parse("Çfarë të lexoj tani?").intent()).isEqualTo(Intent.RECOMMEND);
    }

    @Test
    void recommendNdonjeLiberPerTeLexuarAlbanian() {
        assertThat(parse("Ka ndonjë libër për të lexuar?").intent()).isEqualTo(Intent.RECOMMEND);
    }

    @Test
    void recommendTypoAlbanian() {
        assertThat(parse("Rekomando nje liber").intent()).isEqualTo(Intent.RECOMMEND);
    }

    @Test
    void recommendInflectedFormAlbanian() {
        assertThat(parse("Cfare librash te rekomanduar ka?").intent()).isEqualTo(Intent.RECOMMEND);
    }

    // ---- RECOMMEND must not hijack existing, unrelated intents ----------------------------------

    @Test
    void recommendDoesNotHijackCheapestQuestion() {
        assertThat(parse("Show me my cheapest books").intent()).isEqualTo(Intent.CHEAPEST);
    }

    @Test
    void recommendDoesNotHijackTopAuthorQuestion() {
        assertThat(parse("Which author has the most books?").intent()).isEqualTo(Intent.TOP_AUTHOR);
    }

    @Test
    void recommendDoesNotHijackCountQuestionAlbanian() {
        assertThat(parse("Sa libra kam?").intent()).isEqualTo(Intent.COUNT_BOOKS);
    }

    // ================================================================================================
    // Direction / polarity: "least"/"fewest"/"më pak" flips a ranking intent to ASC instead of being
    // silently dropped and answered as if "most" (DESC) had been asked - see Parsed#direction and
    // Vocabulary#ASCENDING_WORDS.
    // ================================================================================================

    @Test
    void ownerOfLeastBooksEnglish() {
        QueryParser.Parsed p = parse("Who has the least books?");
        assertThat(p.intent()).isEqualTo(Intent.MOST_BOOKS_OWNER);
        assertThat(p.direction()).isEqualTo(QuerySpec.Direction.ASC);
    }

    @Test
    void ownerOfFewestBooksEnglish() {
        QueryParser.Parsed p = parse("Who owns the fewest books?");
        assertThat(p.intent()).isEqualTo(Intent.MOST_BOOKS_OWNER);
        assertThat(p.direction()).isEqualTo(QuerySpec.Direction.ASC);
    }

    @Test
    void ownerOfLeastBooksAlbanian() {
        QueryParser.Parsed p = parse("Kush ka më pak libra?");
        assertThat(p.intent()).isEqualTo(Intent.MOST_BOOKS_OWNER);
        assertThat(p.direction()).isEqualTo(QuerySpec.Direction.ASC);
    }

    @Test
    void topAuthorFewestBooksEnglish() {
        QueryParser.Parsed p = parse("Which author has the fewest books?");
        assertThat(p.intent()).isEqualTo(Intent.TOP_AUTHOR);
        assertThat(p.direction()).isEqualTo(QuerySpec.Direction.ASC);
    }

    @Test
    void leastPopularGenreEnglish() {
        QueryParser.Parsed p = parse("Which genre is least popular?");
        assertThat(p.intent()).isEqualTo(Intent.MOST_POPULAR_GENRE);
        assertThat(p.direction()).isEqualTo(QuerySpec.Direction.ASC);
    }

    @Test
    void genreWithTheFewestBooksAlbanian() {
        QueryParser.Parsed p = parse("Cili zhanër ka më pak libra?");
        assertThat(p.intent()).isEqualTo(Intent.MOST_POPULAR_GENRE);
        assertThat(p.direction()).isEqualTo(QuerySpec.Direction.ASC);
    }

    @Test
    void leastPopularBookEnglish() {
        QueryParser.Parsed p = parse("Which book is the least popular?");
        assertThat(p.intent()).isEqualTo(Intent.MOST_POPULAR_BOOK);
        assertThat(p.direction()).isEqualTo(QuerySpec.Direction.ASC);
    }

    // ---- regression: every existing "most" phrasing must keep defaulting to descending order -------

    @Test
    void mostPhrasingsStillDefaultToDescendingDirection() {
        assertThat(parse("Who owns the most books?").direction()).isEqualTo(QuerySpec.Direction.DESC);
        assertThat(parse("Which author has the most books?").direction()).isEqualTo(QuerySpec.Direction.DESC);
        assertThat(parse("Which is the most popular book?").direction()).isEqualTo(QuerySpec.Direction.DESC);
        assertThat(parse("What is the most popular genre?").direction()).isEqualTo(QuerySpec.Direction.DESC);
        assertThat(parse("Kush ka më shumë libra?").direction()).isEqualTo(QuerySpec.Direction.DESC);
        assertThat(parse("Cili autor ka më shumë libra?").direction()).isEqualTo(QuerySpec.Direction.DESC);
    }

    @Test
    void noExistingExampleQuestionIsMisreadAsAscending() {
        List<String> all = new java.util.ArrayList<>(AgentService.COMMON_EXAMPLES);
        all.addAll(AgentService.ADMIN_ONLY_EXAMPLES);
        for (String example : all) {
            assertThat(parse(example).direction())
                .as("direction for example question: " + example)
                .isNotEqualTo(QuerySpec.Direction.ASC);
        }
    }
}
