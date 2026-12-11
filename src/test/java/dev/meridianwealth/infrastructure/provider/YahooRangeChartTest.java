package dev.meridianwealth.infrastructure.provider;

import static org.assertj.core.api.Assertions.assertThat;

import dev.meridianwealth.domain.Candle;
import dev.meridianwealth.domain.ChartRange;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class YahooRangeChartTest {
    private static final ZoneId SP = ZoneId.of("America/Sao_Paulo");

    private static Candle bar(String isoDate, int hour) {
        long t = LocalDate.parse(isoDate).atTime(hour, 0).atZone(SP).toInstant().toEpochMilli();
        return new Candle(t, 10, 11, 9, 10, 1);
    }

    @Test void everyRangeMapsToAYahooRangeAndABarSizeAndTheThreeDayViewComesFromTheFiveDayOne() {
        assertThat(YahooRangeChart.spec(ChartRange.D1)).containsExactly("1d", "5m");
        assertThat(YahooRangeChart.spec(ChartRange.D3)).containsExactly("5d", "30m");
        assertThat(YahooRangeChart.spec(ChartRange.D5)).containsExactly("5d", "30m");
        assertThat(YahooRangeChart.spec(ChartRange.M1)).containsExactly("1mo", "1d");
        assertThat(YahooRangeChart.spec(ChartRange.M3)).containsExactly("3mo", "1d");
        assertThat(YahooRangeChart.spec(ChartRange.M6)).containsExactly("6mo", "1d");
        assertThat(YahooRangeChart.spec(ChartRange.Y1)).containsExactly("1y", "1d");
        assertThat(YahooRangeChart.spec(ChartRange.Y5)).containsExactly("5y", "1wk");
        assertThat(YahooRangeChart.spec(ChartRange.MAX)).containsExactly("max", "1mo");
    }

    @Test void keepsOnlyTheLastTradingDaysByTheExchangeLocalDate() {
        List<Candle> cs = new ArrayList<>();
        for (String d : List.of("2026-12-01", "2026-12-02", "2026-12-03", "2026-12-04", "2026-12-07")) for (int h = 10; h <= 16; h += 3) cs.add(bar(d, h));
        List<Candle> three = YahooRangeChart.lastDays(cs, SP, 3);
        assertThat(three).hasSize(9);
        assertThat(three.get(0).time()).isEqualTo(bar("2026-12-03", 10).time());
        assertThat(three.get(three.size() - 1).time()).isEqualTo(bar("2026-12-07", 16).time());
        assertThat(YahooRangeChart.lastDays(cs, SP, 5)).as("já são exatamente cinco dias").isEqualTo(cs);
        assertThat(YahooRangeChart.lastDays(cs, SP, 9)).as("menos dias que o pedido: nada é cortado").isEqualTo(cs);
        assertThat(YahooRangeChart.lastDays(List.of(), SP, 3)).isEmpty();
    }

    @Test void aSymbolWithoutAYahooCodeOrUnknownGivesNoChartInsteadOfAnError() {
        YahooRangeChart c = new YahooRangeChart(new YahooClient((url, h) -> { throw new java.io.IOException("não deve chamar"); }), new dev.meridianwealth.infrastructure.crypto.CoinbaseCandleChart((url, h) -> { throw new java.io.IOException("fora"); }));
        assertThat(c.chart("NAO_EXISTE_XYZ", ChartRange.M1)).isEmpty();
        assertThat(c.chart("PETR4", ChartRange.M1)).as("a fonte falhou: vazio, sem exceção").isEmpty();
    }

    @Test void theYahooCodeComesFromTheRegistryAndUnknownSymbolsGetNone() {
        assertThat(YahooRangeChart.yahooCode("PETR4")).isEqualTo("PETR4.SA");
        assertThat(YahooRangeChart.yahooCode("NAOEXISTE")).isNull();
        assertThat(YahooRangeChart.yahooCode("DOGE-EUR")).isNull();
        assertThat(YahooRangeChart.yahooCode(null)).isNull();
    }
}
