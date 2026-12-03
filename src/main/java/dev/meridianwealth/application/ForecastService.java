package dev.meridianwealth.application;

import dev.meridianwealth.domain.Candle;
import dev.meridianwealth.domain.forecast.ReturnForecast;
import dev.meridianwealth.domain.forecast.ReturnForecast.Bands;
import dev.meridianwealth.domain.forecast.ReturnForecast.Coverage;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Projeção probabilística de um ativo (faixas de cenários, nunca um preço único) e a calibração dessa projeção sobre o histórico de todos os ativos acompanhados. A calibração é
 * calculada uma vez por hora (é barata: ordenar janelas de 252 retornos) e vale para todas as projeções.
 */
public class ForecastService {
    public static final Duration TTL = Duration.ofHours(1);
    static final int MAX_BARS = 1500;

    public record HorizonForecast(int horizon, int samples, double[] returns, double[] prices) {
        public HorizonForecast {
            returns = returns.clone();
            prices = prices.clone();
        }

        @Override
        public double[] returns() { return returns.clone(); }

        @Override
        public double[] prices() { return prices.clone(); }
    }

    public record Calibration(Instant computedAt, int assets, List<Coverage> coverage) {
        public Calibration {
            coverage = List.copyOf(coverage);
        }
    }

    /** {@code horizons} vem vazio quando o ativo não tem barras suficientes (nada é estimado). */
    public record View(String symbol, double lastPrice, long lastBarTime, List<HorizonForecast> horizons, Calibration calibration) {
        public View {
            horizons = List.copyOf(horizons);
        }
    }

    private final MarketService market;
    private final AssetHistorySource source;
    private final Clock clock;
    private final AtomicReference<Calibration> cached = new AtomicReference<>();

    public ForecastService(MarketService market, AssetHistorySource source, Clock clock) {
        this.market = market;
        this.source = source;
        this.clock = clock;
    }

    /** @throws IllegalArgumentException ativo desconhecido */
    public View forecast(String symbol) {
        List<Candle> candles;
        try {
            candles = market.candles(symbol, MAX_BARS);
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("Ativo sem dado no sistema: " + symbol);
        }
        Calibration cal = calibration();
        if (candles.isEmpty()) return new View(symbol, Double.NaN, 0, List.of(), cal);
        double[] closes = candles.stream().mapToDouble(Candle::close).toArray();
        int end = closes.length - 1;
        List<HorizonForecast> out = new ArrayList<>();
        for (int h : ReturnForecast.HORIZONS) {
            Bands b = ReturnForecast.bands(closes, end, h, ReturnForecast.LOOKBACK);
            if (b == null) continue;
            double[] r = b.returns(), p = new double[r.length];
            for (int i = 0; i < r.length; i++) p[i] = closes[end] * (1 + r[i]);
            out.add(new HorizonForecast(h, b.samples(), r, p));
        }
        Candle last = candles.get(candles.size() - 1);
        return new View(symbol, last.close(), last.time(), out, cal);
    }

    /** A calibração pooled, refeita no máximo a cada hora. */
    public Calibration calibration() {
        Calibration c = cached.get();
        Instant now = clock.instant();
        if (c != null && now.isBefore(c.computedAt().plus(TTL))) return c;
        List<double[]> series = new ArrayList<>();
        for (AssetHistory a : source.histories()) series.add(a.candles().stream().mapToDouble(Candle::close).toArray());
        List<Coverage> cov = new ArrayList<>();
        for (int h : ReturnForecast.HORIZONS) cov.add(ReturnForecast.walkForward(series, h, ReturnForecast.LOOKBACK));
        Calibration fresh = new Calibration(now, series.size(), cov);
        cached.set(fresh);
        return fresh;
    }
}
