package dev.meridianwealth.application;

import dev.meridianwealth.application.port.BacktestCache;
import dev.meridianwealth.domain.Candle;
import java.time.Duration;
import java.util.List;
import java.util.Optional;

/**
 * Backtest com cache pela versão dos dados: a chave muda somente quando o resultado pode mudar (parâmetros, tamanho da janela, horário e valor exato da última barra e o risco macro),
 * em vez de expirar a cada 30 s e gerar recomputações em rajada.
 */
final class CachedBacktests {
    static final Duration TTL = Duration.ofMinutes(10);

    private final BacktestService backtests;
    private final BacktestCache cache;

    CachedBacktests(BacktestService backtests, BacktestCache cache) {
        this.backtests = backtests;
        this.cache = cache;
    }

    BacktestService.Result run(String symbol, List<Candle> window, int buyScore, int sellScore, int bars, double risk, int periodsPerYear) {
        String key = key(symbol, buyScore, sellScore, bars, window, risk);
        Optional<BacktestService.Result> hit = cache.get(key);
        if (hit.isPresent()) return hit.get();
        BacktestService.Result r = backtests.run(window, buyScore, sellScore, risk, periodsPerYear);
        cache.put(key, r, TTL);
        return r;
    }

    static String key(String symbol, int buyScore, int sellScore, int bars, List<Candle> window, double risk) {
        Candle last = window.get(window.size() - 1);
        return "bt:" + symbol + ":" + buyScore + ":" + sellScore + ":" + bars + ":" + window.size() + ":" + last.time() + ":" + Long.toHexString(Double.doubleToLongBits(last.close())) + ":"
                + Long.toHexString(Double.doubleToLongBits(risk));
    }
}
