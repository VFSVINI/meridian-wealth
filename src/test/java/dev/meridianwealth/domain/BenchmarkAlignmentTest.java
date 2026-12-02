package dev.meridianwealth.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;

class BenchmarkAlignmentTest {
    private static final ZoneId UTC = ZoneOffset.UTC;

    private static Candle bar(LocalDate day, double close) {
        long t = day.atStartOfDay(UTC).plusHours(12).toInstant().toEpochMilli();
        return new Candle(t, close, close, close, close, 1);
    }

    @Test void eachAssetBarGetsTheBenchmarkCloseOfTheSameLocalDay() {
        List<Candle> asset = List.of(bar(LocalDate.of(2026, 3, 2), 10), bar(LocalDate.of(2026, 3, 3), 11), bar(LocalDate.of(2026, 3, 4), 12));
        List<Candle> bench = List.of(bar(LocalDate.of(2026, 3, 2), 100), bar(LocalDate.of(2026, 3, 3), 110), bar(LocalDate.of(2026, 3, 4), 120));
        assertThat(BenchmarkAlignment.alignedCloses(asset, UTC, bench, UTC)).containsExactly(100, 110, 120);
    }

    @Test void aDayWithoutABenchmarkBarInheritsTheLastEarlierClose() {
        List<Candle> asset = List.of(bar(LocalDate.of(2026, 3, 2), 10), bar(LocalDate.of(2026, 3, 3), 11), bar(LocalDate.of(2026, 3, 4), 12));
        List<Candle> bench = List.of(bar(LocalDate.of(2026, 3, 2), 100), bar(LocalDate.of(2026, 3, 4), 120));   // feriado em 3/3 na bolsa do benchmark
        assertThat(BenchmarkAlignment.alignedCloses(asset, UTC, bench, UTC)).containsExactly(100, 100, 120);
    }

    @Test void datesBeforeTheFirstBenchmarkBarUseTheFirstAvailableClose() {
        List<Candle> asset = List.of(bar(LocalDate.of(2026, 2, 27), 9), bar(LocalDate.of(2026, 3, 2), 10));
        List<Candle> bench = List.of(bar(LocalDate.of(2026, 3, 2), 100), bar(LocalDate.of(2026, 3, 3), 110));
        assertThat(BenchmarkAlignment.alignedCloses(asset, UTC, bench, UTC)).containsExactly(100, 100);
    }

    @Test void theDateIsTheLocalDateOfEachExchangeNotTheUtcOne() {
        ZoneId tokyo = ZoneId.of("Asia/Tokyo"), ny = ZoneId.of("America/New_York");
        // 03/03 02:00 UTC = 03/03 11:00 em Tóquio e 02/03 21:00 em Nova York
        long t = LocalDate.of(2026, 3, 3).atStartOfDay(UTC).plusHours(2).toInstant().toEpochMilli();
        List<Candle> asset = List.of(new Candle(t, 1, 1, 1, 1, 1));
        List<Candle> bench = List.of(bar(LocalDate.of(2026, 3, 2), 100), bar(LocalDate.of(2026, 3, 3), 110));
        assertThat(BenchmarkAlignment.alignedCloses(asset, tokyo, bench, UTC)).as("dia 3 em Tóquio").containsExactly(110);
        assertThat(BenchmarkAlignment.alignedCloses(asset, ny, bench, UTC)).as("dia 2 em Nova York").containsExactly(100);
    }

    @Test void theResultHasOneEntryPerAssetBarAndAnEmptyAssetGivesAnEmptyResult() {
        List<Candle> bench = List.of(bar(LocalDate.of(2026, 3, 2), 100));
        assertThat(BenchmarkAlignment.alignedCloses(List.of(), UTC, bench, UTC)).isEmpty();
        assertThat(BenchmarkAlignment.alignedCloses(List.of(bar(LocalDate.of(2026, 3, 2), 1), bar(LocalDate.of(2026, 3, 9), 1)), UTC, bench, UTC)).hasSize(2);
    }
}
