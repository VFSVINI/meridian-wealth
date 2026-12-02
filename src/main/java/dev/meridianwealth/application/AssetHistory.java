package dev.meridianwealth.application;

import dev.meridianwealth.domain.Candle;
import java.util.List;

/**
 * O histórico de um ativo como a validação do motor o lê: barras reais em ordem do tempo, a base de anualização e, quando o ativo tem benchmark, os fechamentos dele já alinhados às
 * barras do ativo pela data local de cada bolsa (nulo sem benchmark).
 */
public record AssetHistory(String symbol, String name, String assetClass, int periodsPerYear, List<Candle> candles, double[] benchmark) {
    public AssetHistory {
        candles = List.copyOf(candles);
        benchmark = benchmark == null ? null : benchmark.clone();
    }

    @Override
    public double[] benchmark() { return benchmark == null ? null : benchmark.clone(); }
}
