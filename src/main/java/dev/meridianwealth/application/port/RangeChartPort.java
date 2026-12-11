package dev.meridianwealth.application.port;

import dev.meridianwealth.domain.Candle;
import dev.meridianwealth.domain.ChartRange;
import java.util.List;
import java.util.Optional;

/** Porta de saída do gráfico por período: barras reais de um ativo para desenhar, sem alimentar o motor. Vazio quando o ativo não tem série ou a fonte não respondeu (nada é estimado). */
public interface RangeChartPort {
    /** {@code zone} é o fuso da bolsa do ativo; {@code source} diz de onde as barras vieram. */
    record Chart(ChartRange range, String source, String zone, List<Candle> candles) {
        public Chart {
            candles = List.copyOf(candles);
        }
    }

    Optional<Chart> chart(String symbol, ChartRange range);
}
