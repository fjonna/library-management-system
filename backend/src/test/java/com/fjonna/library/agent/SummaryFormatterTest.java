package com.fjonna.library.agent;

import static org.assertj.core.api.Assertions.assertThat;

import com.fjonna.library.agent.AgentRepository.Table;
import com.fjonna.library.agent.QuerySpec.Filters;
import com.fjonna.library.book.BookStatus;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

class SummaryFormatterTest {

    private final SummaryFormatter fmt = new SummaryFormatter();

    @Test
    void scalarSummaryFormatsPriceWithCurrencyAndPluralizesCount() {
        QuerySpec spec = new QuerySpec(Aggregate.SUM, Field.PRICE, Filters.NONE, null, null, null);
        String summary = fmt.scalarSummary(spec, false, false, new BigDecimal("41.50"), 3);
        assertThat(summary).contains("$41.50").contains("3 books");
    }

    @Test
    void scalarSummarySingularForOneBook() {
        QuerySpec spec = new QuerySpec(Aggregate.AVG, Field.PAGES, Filters.NONE, null, null, null);
        String summary = fmt.scalarSummary(spec, false, false, 320, 1);
        assertThat(summary).contains("1 book").doesNotContain("1 books");
    }

    @Test
    void scalarSummaryIsFriendlyWhenNoDataAndNeverLeaksNull() {
        QuerySpec spec = new QuerySpec(Aggregate.AVG, Field.PRICE, Filters.NONE, null, null, null);
        String summary = fmt.scalarSummary(spec, false, false, BigDecimal.ZERO, 0);
        assertThat(summary).doesNotContainIgnoringCase("null");
        assertThat(summary).contains("don't have any books with a price");
    }

    @Test
    void scalarSummaryNeverShowsRawFilterKeysAndIsBilingual() {
        Filters f = new Filters("fantasy", null, null, null, null, null, null, null);
        QuerySpec spec = new QuerySpec(Aggregate.AVG, Field.PAGES, f, null, null, null);

        String english = fmt.scalarSummary(spec, false, false, 320, 2);
        assertThat(english).contains("Fantasy").doesNotContain("genre=");

        String albanian = fmt.scalarSummary(spec, false, true, 320, 2);
        assertThat(albanian).contains("Fantasy").doesNotContain("genre=").doesNotContainIgnoringCase("average");
    }

    @Test
    void noMatchMessageDescribesActiveFiltersInPlainLanguage() {
        Filters f = new Filters("fantasy", null, null, null, null, null, 300, null);
        QuerySpec spec = new QuerySpec(Aggregate.LIST, null, f, null, null, null);
        String msg = fmt.noMatchMessage(spec, false, false);
        assertThat(msg).contains("Fantasy").contains("300").contains("pages").doesNotContain("genre=").doesNotContain("pages>");
    }

    @Test
    void noMatchMessageWithNoFiltersIsGeneric() {
        QuerySpec spec = new QuerySpec(Aggregate.LIST, null, Filters.NONE, null, null, null);
        assertThat(fmt.noMatchMessage(spec, true, false)).isEqualTo("No books found in the whole library.");
    }

    @Test
    void groupSummaryNamesTopGroupAndValue() {
        QuerySpec spec = new QuerySpec(Aggregate.GROUP_COUNT, null, Filters.NONE, GroupBy.USER, null, null);
        Table t = new Table(List.of("User", "Books"), List.of(List.of("alice", 5L), List.of("bob", 2L)));
        assertThat(fmt.groupSummary(spec, true, false, t)).contains("alice").contains("5");
    }

    @Test
    void groupSummaryNamesBothGroupsOnATieOfTwoInEnglish() {
        QuerySpec spec = new QuerySpec(Aggregate.GROUP_COUNT, null, Filters.NONE, GroupBy.USER, null, null);
        Table t = new Table(List.of("User", "Books"),
            List.of(List.of("fjofjo", 2L), List.of("xhesi", 2L), List.of("bob", 1L)));
        assertThat(fmt.groupSummary(spec, true, false, t))
            .isEqualTo("fjofjo and xhesi are tied with 2 books each.");
    }

    @Test
    void groupSummaryNamesAllGroupsOnATieOfThreeInEnglish() {
        QuerySpec spec = new QuerySpec(Aggregate.GROUP_COUNT, null, Filters.NONE, GroupBy.USER, null, null);
        Table t = new Table(List.of("User", "Books"),
            List.of(List.of("a", 2L), List.of("b", 2L), List.of("c", 2L), List.of("bob", 1L)));
        assertThat(fmt.groupSummary(spec, true, false, t))
            .isEqualTo("a, b and c are tied with 2 books each.");
    }

    @Test
    void groupSummaryNamesTieOfTwoInAlbanian() {
        QuerySpec spec = new QuerySpec(Aggregate.GROUP_COUNT, null, Filters.NONE, GroupBy.USER, null, null);
        Table t = new Table(List.of("User", "Books"),
            List.of(List.of("fjofjo", 2L), List.of("xhesi", 2L), List.of("bob", 1L)));
        assertThat(fmt.groupSummary(spec, true, true, t))
            .isEqualTo("fjofjo dhe xhesi kanë nga 2 libra secili.");
    }

    @Test
    void groupSummaryNamesTieOfThreeInAlbanian() {
        QuerySpec spec = new QuerySpec(Aggregate.GROUP_COUNT, null, Filters.NONE, GroupBy.USER, null, null);
        Table t = new Table(List.of("User", "Books"),
            List.of(List.of("a", 2L), List.of("b", 2L), List.of("c", 2L), List.of("bob", 1L)));
        assertThat(fmt.groupSummary(spec, true, true, t))
            .isEqualTo("a, b dhe c kanë nga 2 libra secili.");
    }

    @Test
    void groupSummaryWithNoTieStillNamesOnlyTheWinner() {
        QuerySpec spec = new QuerySpec(Aggregate.GROUP_COUNT, null, Filters.NONE, GroupBy.USER, null, null);
        Table t = new Table(List.of("User", "Books"), List.of(List.of("alice", 5L), List.of("bob", 2L)));
        assertThat(fmt.groupSummary(spec, true, false, t))
            .isEqualTo("alice has the most books (5) among 2 users.");
        assertThat(fmt.groupSummary(spec, true, true, t))
            .isEqualTo("alice ka më shumë libra (5) mes 2 përdoruesve.");
    }

    @Test
    void listSummaryNamesBothBooksOnATiedOrderByValue() {
        QuerySpec spec = new QuerySpec(Aggregate.LIST, null, Filters.NONE, null,
            new QuerySpec.OrderBy(Field.PAGES, QuerySpec.Direction.DESC), null);
        Table t = new Table(List.of("ID", "Title", "Author", "Genre", "Status", "Price", "Pages"),
            List.of(
                List.of(1, "Dune", "Frank Herbert", "sci-fi", "TO_READ", BigDecimal.ONE, 600),
                List.of(2, "War and Peace", "Tolstoy", "fiction", "TO_READ", BigDecimal.ONE, 600),
                List.of(3, "Short Book", "Someone", "fiction", "TO_READ", BigDecimal.ONE, 100)));
        assertThat(fmt.listSummary(spec, false, false, t))
            .isEqualTo("'Dune' and 'War and Peace' are tied with 600 pages each.");
    }

    @Test
    void listSummaryWithNoTieStillNamesOnlyTheWinner() {
        QuerySpec spec = new QuerySpec(Aggregate.LIST, null, Filters.NONE, null,
            new QuerySpec.OrderBy(Field.PAGES, QuerySpec.Direction.DESC), null);
        Table t = new Table(List.of("ID", "Title", "Author", "Genre", "Status", "Price", "Pages"),
            List.of(
                List.of(1, "Dune", "Frank Herbert", "sci-fi", "TO_READ", BigDecimal.ONE, 600),
                List.of(2, "Short Book", "Someone", "fiction", "TO_READ", BigDecimal.ONE, 100)));
        assertThat(fmt.listSummary(spec, false, false, t))
            .isEqualTo("The book with the highest pages in your library is 'Dune'.");
    }

    @Test
    void understoodAsListsAggregateFieldAndFilters() {
        Filters f = new Filters("fantasy", null, null, null, null, null, null, null);
        QuerySpec spec = new QuerySpec(Aggregate.AVG, Field.PAGES, f, null, null, null);
        String understood = fmt.understoodAs(spec, false);
        assertThat(understood).containsIgnoringCase("average").contains("pages").contains("genre=fantasy");
    }

    // ---- column projection ("only the authors", etc.) -------------------------------------------

    @Test
    void titleForAuthorProjectionIsPluralFieldName() {
        QuerySpec spec = new QuerySpec(Aggregate.LIST, Field.AUTHOR, Filters.NONE, null, null, null);
        assertThat(fmt.title(spec)).isEqualTo("Authors");
    }

    @Test
    void titleForGenreProjectionIsPluralFieldName() {
        QuerySpec spec = new QuerySpec(Aggregate.LIST, Field.GENRE, Filters.NONE, null, null, null);
        assertThat(fmt.title(spec)).isEqualTo("Genres");
    }

    @Test
    void listSummaryForAuthorProjectionNarratesCountNotOneRow() {
        QuerySpec spec = new QuerySpec(Aggregate.LIST, Field.AUTHOR, Filters.NONE, null, null, null);
        Table t = new Table(List.of("Author"), List.of(List.of("Frank Herbert"), List.of("George Orwell")));
        assertThat(fmt.listSummary(spec, false, false, t))
            .isEqualTo("2 authors in your library are shown below.");
    }

    @Test
    void listSummaryForAuthorProjectionIsSingularForOneResult() {
        QuerySpec spec = new QuerySpec(Aggregate.LIST, Field.AUTHOR, Filters.NONE, null, null, null);
        Table t = new Table(List.of("Author"), List.of(List.of("Frank Herbert")));
        assertThat(fmt.listSummary(spec, false, false, t))
            .isEqualTo("1 author in your library are shown below.");
    }

    @Test
    void listSummaryForGenreProjectionIsBilingual() {
        QuerySpec spec = new QuerySpec(Aggregate.LIST, Field.GENRE, Filters.NONE, null, null, null);
        Table t = new Table(List.of("Genre"), List.of(List.of("Fantasy"), List.of("Sci-Fi"), List.of("History")));

        assertThat(fmt.listSummary(spec, true, false, t))
            .isEqualTo("3 genres in the whole library are shown below.");
        assertThat(fmt.listSummary(spec, true, true, t))
            .isEqualTo("3 zhanre në bibliotekë janë më poshtë.");
    }

    @Test
    void listSummaryForAuthorProjectionInAlbanianIsSingularCorrect() {
        QuerySpec spec = new QuerySpec(Aggregate.LIST, Field.AUTHOR, Filters.NONE, null, null, null);
        Table t = new Table(List.of("Author"), List.of(List.of("Frank Herbert")));
        assertThat(fmt.listSummary(spec, false, true, t))
            .isEqualTo("1 autor që ke janë më poshtë.");
    }

    @Test
    void statusLabelIsFriendlyInBothLanguages() {
        assertThat(SummaryFormatter.statusLabel(BookStatus.COMPLETED, false)).isEqualTo("completed");
        assertThat(SummaryFormatter.statusLabel(BookStatus.READING, false)).isEqualTo("currently reading");
        assertThat(SummaryFormatter.statusLabel(BookStatus.TO_READ, false)).isEqualTo("to read");
        assertThat(SummaryFormatter.statusLabel(BookStatus.COMPLETED, true)).isEqualTo("të përfunduara");
        assertThat(SummaryFormatter.statusLabel(BookStatus.READING, true)).isEqualTo("duke i lexuar");
        assertThat(SummaryFormatter.statusLabel(BookStatus.TO_READ, true)).isEqualTo("për t'u lexuar");
    }
}
