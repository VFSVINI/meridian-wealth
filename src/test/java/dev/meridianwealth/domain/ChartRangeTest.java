package dev.meridianwealth.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ChartRangeTest {
    @Test void parsesEveryKeyIgnoringCaseAndSpacesAndRejectsTheRest() {
        for (ChartRange r : ChartRange.values()) {
            assertThat(ChartRange.parse(r.key())).contains(r);
            assertThat(ChartRange.parse(" " + r.key().toLowerCase() + " ")).contains(r);
        }
        assertThat(ChartRange.parse("2A")).isEmpty();
        assertThat(ChartRange.parse("")).isEmpty();
        assertThat(ChartRange.parse(null)).isEmpty();
    }

    @Test void theKeysAreTheOnesTheScreenShowsAndOnlyTheShortOnesAreIntraday() {
        assertThat(java.util.Arrays.stream(ChartRange.values()).map(ChartRange::key)).containsExactly("1D", "3D", "5D", "1M", "3M", "6M", "1A", "5A", "MAX");
        assertThat(java.util.Arrays.stream(ChartRange.values()).filter(ChartRange::intraday)).containsExactly(ChartRange.D1, ChartRange.D3, ChartRange.D5);
        assertThat(ChartRange.Y5.barSize()).isEqualTo("1 semana");
        assertThat(ChartRange.MAX.barSize()).isEqualTo("1 mês");
        assertThat(ChartRange.D1.label()).isEqualTo("1 dia");
    }
}
