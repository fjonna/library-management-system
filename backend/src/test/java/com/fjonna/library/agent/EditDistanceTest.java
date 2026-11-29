package com.fjonna.library.agent;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class EditDistanceTest {

    @Test
    void levenshteinOfIdenticalStringsIsZero() {
        assertThat(EditDistance.levenshtein("fantasy", "fantasy")).isZero();
    }

    @Test
    void levenshteinCountsSingleSubstitution() {
        assertThat(EditDistance.levenshtein("fantasy", "fantsay")).isEqualTo(2);
        assertThat(EditDistance.levenshtein("book", "boot")).isEqualTo(1);
    }

    @Test
    void veryShortWordsRequireExactMatch() {
        assertThat(EditDistance.closeEnough("sa", "sa")).isTrue();
        assertThat(EditDistance.closeEnough("so", "sa")).isFalse();
        assertThat(EditDistance.closeEnough("ne", "nen")).isFalse();
    }

    /**
     * The 4-letter floor does let a few short, common words collide at distance 1 (e.g. "most" ~
     * "cost") - that's accepted at this raw level and absorbed by callers that make a structural
     * decision from a single match: {@link Vocabulary#matchExplicitField} skips this fallback
     * entirely (see {@link VocabularyTest#matchExplicitFieldIgnoresTheMostCostCollision}), and the
     * fallback "did you mean" scorer treats one match as just one signal among several.
     */
    @Test
    void fourLetterWordsToleratesOneEdit() {
        assertThat(EditDistance.closeEnough("most", "cost")).isTrue();
        assertThat(EditDistance.closeEnough("book", "boot")).isTrue();
        assertThat(EditDistance.closeEnough("xost", "zebra")).isFalse();
    }

    @Test
    void mediumWordsToleratesOneTypo() {
        assertThat(EditDistance.closeEnough("fantsy", "fantasy")).isTrue();
        assertThat(EditDistance.closeEnough("cheep", "cheap")).isTrue();
        assertThat(EditDistance.closeEnough("chexx", "cheap")).isFalse();
    }

    @Test
    void longWordsTolerateTwoTypos() {
        assertThat(EditDistance.closeEnough("expesnive", "expensive")).isTrue();
        assertThat(EditDistance.closeEnough("expsnsive", "expensive")).isTrue();
    }

    @Test
    void toleranceScalesWithReferenceLength() {
        assertThat(EditDistance.toleranceFor(3)).isZero();
        assertThat(EditDistance.toleranceFor(4)).isEqualTo(1);
        assertThat(EditDistance.toleranceFor(7)).isEqualTo(1);
        assertThat(EditDistance.toleranceFor(8)).isEqualTo(2);
    }
}
