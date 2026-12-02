package dev.meridianwealth.application;

import dev.meridianwealth.domain.BenchmarkAlignment;
import dev.meridianwealth.domain.Candle;
import dev.meridianwealth.domain.Instrument;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Os históricos para a validação, lidos do estado de mercado: tudo que tem barras, com o benchmark alinhado. Índices ficam de fora (são referência, não negociáveis). */
public class MarketHistories implements AssetHistorySource {
    static final int MAX_BARS = 1500;

    private final MarketService market;

    public MarketHistories(MarketService market) { this.market = market; }

    @Override
    public List<AssetHistory> histories() {
        List<Instrument> universe = market.universe();
        Map<String, Instrument> by = new HashMap<>();
        universe.forEach(i -> by.put(i.symbol(), i));
        Map<String, List<Candle>> cache = new HashMap<>();
        List<AssetHistory> out = new ArrayList<>();
        for (Instrument i : universe) {
            if ("Índice".equals(i.assetClass())) continue;
            List<Candle> cs = cache.computeIfAbsent(i.symbol(), s -> market.candles(s, MAX_BARS));
            if (cs.isEmpty()) continue;
            double[] bench = null;
            Instrument b = i.benchmark() == null ? null : by.get(i.benchmark());
            if (b != null && !b.symbol().equals(i.symbol())) {
                List<Candle> bc = cache.computeIfAbsent(b.symbol(), s -> market.candles(s, MAX_BARS));
                if (!bc.isEmpty()) bench = BenchmarkAlignment.alignedCloses(cs, i.exchange().zone(), bc, b.exchange().zone());
            }
            out.add(new AssetHistory(i.symbol(), i.name(), i.assetClass(), i.periodsPerYear(), cs, bench));
        }
        return out;
    }
}
