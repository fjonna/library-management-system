package com.fjonna.library.agent;

import static org.assertj.core.api.Assertions.assertThat;

import com.fjonna.library.book.BookStatus;
import java.util.List;
import org.junit.jupiter.api.Test;

class VocabularyTest {

    private final Vocabulary vocab = new Vocabulary();

    @Test
    void fuzzyContainsMatchesExactPhrase() {
        assertThat(vocab.fuzzyContains("how many books do i have", "how many")).isTrue();
    }

    @Test
    void fuzzyContainsToleratesOneTypoPerWord() {
        assertThat(vocab.fuzzyContains("show my fantsy books", "fantasy")).isTrue();
        assertThat(vocab.fuzzyContains("show the most expesnive book", "expensive")).isTrue();
    }

    @Test
    void fuzzyContainsRejectsUnrelatedText() {
        assertThat(vocab.fuzzyContains("what is the weather today", "expensive")).isFalse();
    }

    /**
     * The general-purpose matcher does now tolerate this specific 4-letter collision (see
     * {@link EditDistanceTest#fourLetterWordsToleratesOneEdit}) - safety for this exact phrase comes
     * from {@link #matchExplicitFieldIgnoresTheMostCostCollision} instead, since that is the only
     * place a "cost" match actually redirects a structural decision (which column to aggregate).
     */
    @Test
    void fuzzyContainsNowToleratesTheMostCostCollisionAtTheRawLevel() {
        assertThat(vocab.fuzzyContains("who owns the most books", "cost")).isTrue();
    }

    @Test
    void matchExplicitFieldIgnoresTheMostCostCollision() {
        assertThat(vocab.matchExplicitField("who owns the most books")).isNull();
        assertThat(vocab.matchExplicitField("what is the cost of my books")).isEqualTo(Field.PRICE);
    }

    @Test
    void matchStatusRecognizesEnglishAndAlbanian() {
        assertThat(vocab.matchStatus("how many books are unread?")).isEqualTo(BookStatus.TO_READ);
        assertThat(vocab.matchStatus("sa libra kam pa lexuar?")).isEqualTo(BookStatus.TO_READ);
        assertThat(vocab.matchStatus("books i am currently reading")).isEqualTo(BookStatus.READING);
        assertThat(vocab.matchStatus("books i have completed")).isEqualTo(BookStatus.COMPLETED);
        assertThat(vocab.matchStatus("show me all my books")).isNull();
    }

    @Test
    void matchExplicitFieldPrefersPagesOverPrice() {
        assertThat(vocab.matchExplicitField("average pages of my books")).isEqualTo(Field.PAGES);
        assertThat(vocab.matchExplicitField("average price of my books")).isEqualTo(Field.PRICE);
        assertThat(vocab.matchExplicitField("books by author")).isEqualTo(Field.AUTHOR);
    }

    @Test
    void matchNumberReadsDigitsAndWordsInBothLanguages() {
        assertThat(vocab.matchNumber("show the top 3 books")).isEqualTo(3);
        assertThat(vocab.matchNumber("show the top five books")).isEqualTo(5);
        assertThat(vocab.matchNumber("trego 2 libra")).isEqualTo(2);
        assertThat(vocab.matchNumber("show the top twenty books")).isEqualTo(20);
    }

    @Test
    void findKnownValueMatchesExactAndTypoedGenre() {
        List<String> genres = List.of("fantasy", "sci-fi");
        assertThat(vocab.findKnownValue("show my fantasy books", genres)).isEqualTo("fantasy");
        assertThat(vocab.findKnownValue("show my fantsy books", genres)).isEqualTo("fantasy");
        assertThat(vocab.findKnownValue("show my sci-fi books", genres)).isEqualTo("sci-fi");
        assertThat(vocab.findKnownValue("show my horror books", genres)).isNull();
    }

    @Test
    void findKnownValueMatchesMultiWordAuthor() {
        List<String> authors = List.of("frank herbert", "j.r.r. tolkien");
        assertThat(vocab.findKnownValue("books by frank herbert", authors)).isEqualTo("frank herbert");
        assertThat(vocab.findKnownValue("longest book by tolkien", List.of("tolkien"))).isEqualTo("tolkien");
    }

    // ---- prefix/stem matching for inflected Albanian and English word forms (item 2) ---------------

    @Test
    void matchesKeywordBridgesAlbanianAuthorInflections() {
        assertThat(Vocabulary.matchesKeyword("autori", "autor")).isTrue();   // definite singular
        assertThat(Vocabulary.matchesKeyword("autoret", "autor")).isTrue();  // definite plural (autorët)
        assertThat(Vocabulary.matchesKeyword("autoreve", "autor")).isTrue(); // dative plural (autorëve)
    }

    @Test
    void matchesKeywordBridgesAlbanianLiberLibratFamily() {
        assertThat(Vocabulary.matchesKeyword("liber", "libr")).isTrue();   // libër (epenthetic vowel)
        assertThat(Vocabulary.matchesKeyword("librat", "libr")).isTrue();  // definite plural
        assertThat(Vocabulary.matchesKeyword("librave", "libr")).isTrue(); // dative plural
    }

    @Test
    void matchesKeywordBridgesAlbanianTitleAndGenreInflections() {
        assertThat(Vocabulary.matchesKeyword("titujt", "titu")).isTrue();   // irregular plural of titull
        assertThat(Vocabulary.matchesKeyword("tituj", "titu")).isTrue();
        assertThat(Vocabulary.matchesKeyword("zhanret", "zhanr")).isTrue(); // definite plural of zhanër
        assertThat(Vocabulary.matchesKeyword("zhaner", "zhanr")).isTrue();  // bare form, via typo tolerance
    }

    @Test
    void matchesKeywordBridgesEnglishPlurals() {
        assertThat(Vocabulary.matchesKeyword("authors", "author")).isTrue();
        assertThat(Vocabulary.matchesKeyword("titles", "title")).isTrue();
        assertThat(Vocabulary.matchesKeyword("genres", "genre")).isTrue();
        assertThat(Vocabulary.matchesKeyword("prices", "price")).isTrue();
    }

    @Test
    void matchesKeywordStillRejectsUnrelatedShortWords() {
        assertThat(Vocabulary.matchesKeyword("cat", "dog")).isFalse();
        assertThat(Vocabulary.matchesKeyword("author", "genre")).isFalse();
    }

    @Test
    void authorInflectedFormsResolveToAuthorFieldViaMatchExplicitField() {
        assertThat(vocab.matchExplicitField("sa libra kam nga autori")).isEqualTo(Field.AUTHOR);
        assertThat(vocab.matchExplicitField("cili eshte autoret me shume libra")).isEqualTo(Field.AUTHOR);
    }

    @Test
    void titleStemResolvesToTitleFieldViaMatchExplicitField() {
        assertThat(vocab.matchExplicitField("sa tituj kam")).isEqualTo(Field.TITLE);
    }
}
