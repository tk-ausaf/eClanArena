package com.clanarena.ratings;

import com.clanarena.common.Colors;
import com.clanarena.common.Slugs;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class EloMathTest {

    @Test
    void equalRatingsExpectHalf() {
        assertThat(EloService.expected(1200, 1200)).isCloseTo(0.5, within(1e-9));
    }

    @Test
    void fourHundredPointGapIsTenToOne() {
        assertThat(EloService.expected(1600, 1200)).isCloseTo(10.0 / 11.0, within(1e-9));
    }

    @Test
    void kFactorDropsAfterFifteenGames() {
        assertThat(EloService.playerK(0)).isEqualTo(40);
        assertThat(EloService.playerK(14)).isEqualTo(40);
        assertThat(EloService.playerK(15)).isEqualTo(24);
    }

    @Test
    void contrastHelpers() {
        assertThat(Colors.contrast("#FFFFFF", "#000000")).isCloseTo(21.0, within(0.01));
        assertThat(Colors.readableOn("#0F6E56")).isEqualTo("#FFFFFF");
        assertThat(Colors.readableOn("#F4C0D1")).isEqualTo("#1A1A1A");
        assertThat(Colors.tooSimilar("#0F6E56", "#0F6E57")).isTrue();
    }

    @Test
    void slugsRejectReservedWords() {
        assertThat(Slugs.slugify("Kochi Kings!")).isEqualTo("kochi-kings");
        assertThat(Slugs.isReserved("admin")).isTrue();
        assertThat(Slugs.PATTERN.matcher("tuskers").matches()).isTrue();
        assertThat(Slugs.PATTERN.matcher("-bad").matches()).isFalse();
    }
}
