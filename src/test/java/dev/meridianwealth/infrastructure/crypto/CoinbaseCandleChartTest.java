package dev.meridianwealth.infrastructure.crypto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.meridianwealth.domain.Candle;
import dev.meridianwealth.domain.ChartRange;
import java.io.IOException;
import java.util.List;
import org.junit.jupiter.api.Test;

class CoinbaseCandleChartTest {
    @Test void parsesNewestFirstIntoTimeOrderWithOhlcInTheRightColumnsAndKeepsOnlyTheLast() throws IOException {
        String json = "[[1700000600,9,12,10,11,5],[1700000300,8,11,9,10,4],[1700000000,7,10,8,9,3]]";
        List<Candle> c = CoinbaseCandleChart.parse(json, 2);
        assertThat(c).hasSize(2);
        assertThat(c.get(0).time()).isEqualTo(1700000300_000L);
        assertThat(c.get(1)).isEqualTo(new Candle(1700000600_000L, 10, 12, 9, 11, 5));
        assertThat(CoinbaseCandleChart.parse(json, 10)).hasSize(3);
    }

    @Test void skipsShortRowsAndNonPositiveClosesAndRejectsUnexpectedShapes() throws IOException {
        assertThat(CoinbaseCandleChart.parse("[[1,2,3],[1700000000,1,1,1,0,1],[1700000300,1,2,1,1.5,1]]", 10)).hasSize(1);
        assertThatThrownBy(() -> CoinbaseCandleChart.parse("{}", 10)).isInstanceOf(IOException.class);
    }

    @Test void everyRangeUpToOneYearHasAGranularityAndFiveYearsAndMaxAreNotCovered() {
        assertThat(CoinbaseCandleChart.spec(ChartRange.D1)).containsExactly(300, 288);
        assertThat(CoinbaseCandleChart.spec(ChartRange.D3)).containsExactly(3600, 72);
        assertThat(CoinbaseCandleChart.spec(ChartRange.D5)).containsExactly(3600, 120);
        assertThat(CoinbaseCandleChart.spec(ChartRange.Y1)).containsExactly(86400, 300);
        assertThat(CoinbaseCandleChart.spec(ChartRange.Y5)).isNull();
        assertThat(CoinbaseCandleChart.spec(ChartRange.MAX)).isNull();
    }

    @Test void chartUsesTheCoinbasePairAndReturnsEmptyOnBadPairUncoveredRangeOrFailure() {
        String json = "[[1700000300,8,11,9,10,4],[1700000000,7,10,8,9,3]]";
        CoinbaseCandleChart ok = new CoinbaseCandleChart((url, h) -> {
            assertThat(url).isEqualTo("https://api.exchange.coinbase.com/products/UNI-USD/candles?granularity=300");
            return json;
        });
        var chart = ok.chart("UNI-USD", ChartRange.D1).orElseThrow();
        assertThat(chart.source()).isEqualTo("Coinbase");
        assertThat(chart.candles()).hasSize(2);
        assertThat(ok.chart("UNI-USD", ChartRange.Y5)).isEmpty();
        assertThat(ok.chart("../etc/passwd", ChartRange.D1)).isEmpty();
        assertThat(ok.chart("uni-usd", ChartRange.D1)).as("só maiúsculas").isEmpty();
        assertThat(new CoinbaseCandleChart((u, h) -> { throw new IOException("fora"); }).chart("UNI-USD", ChartRange.D1)).isEmpty();
        assertThat(new CoinbaseCandleChart((u, h) -> "[[1700000000,8,11,9,10,4]]").chart("UNI-USD", ChartRange.D1)).as("uma barra só não desenha gráfico").isEmpty();
    }
}
