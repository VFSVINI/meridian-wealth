package dev.meridianwealth.application;

import dev.meridianwealth.domain.Candle;
import dev.meridianwealth.domain.TimingEngine;
import dev.meridianwealth.domain.validation.EngineValidation;
import dev.meridianwealth.domain.validation.EngineValidation.HorizonStat;
import dev.meridianwealth.domain.validation.EngineValidation.Observation;
import dev.meridianwealth.domain.validation.EngineValidation.StrategyResult;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Painel de validação do motor (item #58). Refaz a nota do motor em cada barra do histórico real usando só as barras até ela (nunca olhando o futuro), junta com o retorno que veio depois
 * e mede a relação. Custa alguns segundos, então roda em segundo plano: a primeira visita recebe "calculando", as seguintes o resultado, guardado por uma hora (e refeito sem
 * bloquear ninguém quando vence).
 *
 * <p>O risco macro de hoje <b>não</b> entra na nota histórica (não existe o de cada dia passado) e a nota usa o benchmark de cada ativo alinhado por data, como o motor ao vivo.
 */
public class ValidationService {
    public static final int[] HORIZONS = {5, 20, 60};
    public static final double BUY_SCORE = 40;
    /** Custo por troca de posição (corretagem e spread de um investidor comum, em fração do valor): suposição do produto, dita na tela. */
    public static final double COST_PER_SIDE = 0.001;
    public static final long SEED = 2026;
    public static final int RESAMPLES = 300;
    static final Duration TTL = Duration.ofHours(1);
    /** Uma barra que sobe ou cai mais que isso de uma vez é quase sempre desdobramento ou grupamento sem ajuste na fonte, não retorno: o ativo inteiro fica de fora da validação. */
    public static final double MAX_ONE_BAR_MOVE = 0.5;

    public record StrategySummary(double buyScore, double costPerSide, int assets, int beatBuyHold, double meanReturn, double meanBuyHoldReturn, double meanSharpe, double meanBuyHoldSharpe,
                                  double meanMaxDrawdown, double meanBuyHoldMaxDrawdown, double meanTrades, double meanExposure) {}

    /** Ativo deixado de fora e por quê. */
    public record Excluded(String symbol, String reason) {}

    public record Result(Instant computedAt, int assets, int bars, int firstBars, int lastBars, List<HorizonStat> horizons, StrategySummary strategy, List<Excluded> excluded) {
        public Result {
            horizons = List.copyOf(horizons);
            excluded = List.copyOf(excluded);
        }
    }

    public record View(boolean computing, Result result) {}

    private final AssetHistorySource source;
    private final TimingEngine engine;
    private final Clock clock;
    private final AtomicReference<Result> cached = new AtomicReference<>();
    private final AtomicBoolean computing = new AtomicBoolean();
    private volatile Instant failedAt = Instant.MIN;

    private final java.util.function.Consumer<Result> onComputed;

    public ValidationService(AssetHistorySource source, TimingEngine engine, Clock clock) { this(source, engine, clock, r -> { }); }

    /** {@code onComputed} recebe cada resultado novo (o selo de data usa); uma falha dele nunca derruba o cálculo. */
    public ValidationService(AssetHistorySource source, TimingEngine engine, Clock clock, java.util.function.Consumer<Result> onComputed) {
        this.source = source;
        this.engine = engine;
        this.clock = clock;
        this.onComputed = onComputed;
    }

    private static String num(Double v) { return v == null ? "null" : String.format(java.util.Locale.ROOT, "%.6f", v); }

    /** O conteúdo que o selo de data cobre, em texto estável: os números da validação, sem a hora do cálculo (o selo tem a sua). Mesmo resultado, mesmo texto. */
    public static String canonical(Result r) {
        StringBuilder sb = new StringBuilder("assets=").append(r.assets()).append(";bars=").append(r.firstBars()).append('-').append(r.lastBars());
        for (HorizonStat h : r.horizons()) {
            sb.append(";h").append(h.horizon()).append(":n=").append(h.n()).append(",ic=").append(num(h.ic())).append(",lo=").append(num(h.icLow())).append(",hi=").append(num(h.icHigh())).append(",v=").append(h.verdict());
            for (EngineValidation.BandStat b : h.bands()) sb.append(",b").append(b.n()).append('=').append(num(b.hitRate()));
        }
        StrategySummary st = r.strategy();
        sb.append(";strategy=").append(st.assets()).append(',').append(st.beatBuyHold()).append(',').append(num(st.meanReturn())).append(',').append(num(st.meanSharpe())).append(',').append(num(st.meanMaxDrawdown()));
        r.excluded().forEach(x -> sb.append(";excluded=").append(x.symbol()));
        return sb.toString();
    }

    /** O resultado guardado (mesmo vencido) e se há um cálculo em andamento; dispara o cálculo em segundo plano quando falta ou venceu. */
    public View view() {
        Result r = cached.get();
        Instant now = clock.instant();
        boolean stale = r == null || now.isAfter(r.computedAt().plus(TTL));
        if (stale && now.isAfter(failedAt.plus(Duration.ofMinutes(2))) && computing.compareAndSet(false, true)) {
            Thread worker = new Thread(() -> {
                try {
                    Result fresh = compute();
                    cached.set(fresh);
                    try {
                        onComputed.accept(fresh);
                    } catch (RuntimeException ignored) {
                        // o selo é um extra: falhar em selar não pode esconder o resultado
                    }
                } catch (RuntimeException e) {
                    failedAt = clock.instant();
                } finally {
                    computing.set(false);
                }
            }, "validation-compute");
            worker.setDaemon(true);
            worker.setPriority(Thread.MIN_PRIORITY);
            worker.start();
        }
        return new View(computing.get(), cached.get());
    }

    /** Trabalhadores do cálculo: no máximo 2 e nunca mais que as CPUs. São threads comuns (não virtuais), para o sistema operacional repartir a CPU com o servidor web. */
    static int workers() { return Math.max(1, Math.min(2, Runtime.getRuntime().availableProcessors())); }

    private static final java.util.concurrent.atomic.AtomicInteger WORKER_SEQ = new java.util.concurrent.atomic.AtomicInteger();

    static Thread workerThread(Runnable r) {
        Thread t = new Thread(r, "validation-worker-" + WORKER_SEQ.incrementAndGet());
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        return t;
    }

    /** Calcula agora, de forma síncrona (o serviço em segundo plano e os testes usam esta). */
    public Result compute() {
        List<AssetHistory> assets = new ArrayList<>();
        List<Excluded> excluded = new ArrayList<>();
        for (AssetHistory a : source.histories()) {
            double jump = largestOneBarMove(a.candles());
            if (jump > MAX_ONE_BAR_MOVE) excluded.add(new Excluded(a.symbol(), "salto de " + Math.round(jump * 100) + "% numa barra: provável desdobramento ou grupamento sem ajuste na fonte"));
            else assets.add(a);
        }
        record Prepared(String symbol, double[] closes, double[] scores) {}
        List<Prepared> prepared = new ArrayList<>();
        try (var pool = Executors.newFixedThreadPool(workers(), ValidationService::workerThread)) {
            List<Future<Prepared>> jobs = new ArrayList<>();
            for (AssetHistory a : assets) {
                if (a.candles().size() < TimingEngine.MIN_BARS + HORIZONS[0] + 3) continue;
                jobs.add(pool.submit(() -> new Prepared(a.symbol(), closes(a.candles()), scores(a))));
            }
            for (Future<Prepared> f : jobs) prepared.add(f.get());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Validação interrompida", e);
        } catch (ExecutionException e) {
            throw new IllegalStateException("Falha ao refazer as notas do motor", e.getCause());
        }
        List<HorizonStat> horizons = new ArrayList<>();
        for (int h : HORIZONS) {
            List<List<Observation>> per = new ArrayList<>();
            for (Prepared p : prepared) per.add(observations(p.closes(), p.scores(), h));
            horizons.add(EngineValidation.horizon(h, per, SEED + h, RESAMPLES));
        }
        int n = prepared.size(), beat = 0;
        double[] sum = new double[9];
        int minBars = Integer.MAX_VALUE, maxBars = 0, totalBars = 0;
        for (Prepared p : prepared) {
            StrategyResult s = EngineValidation.strategy(p.closes(), p.scores(), BUY_SCORE, COST_PER_SIDE);
            if (s.totalReturn() > s.buyHoldReturn()) beat++;
            double[] v = {s.totalReturn(), s.buyHoldReturn(), s.sharpe(), s.buyHoldSharpe(), s.maxDrawdown(), s.buyHoldMaxDrawdown(), s.trades(), s.exposure(), 0};
            for (int i = 0; i < 8; i++) sum[i] += v[i];
            minBars = Math.min(minBars, p.closes().length);
            maxBars = Math.max(maxBars, p.closes().length);
            totalBars += p.closes().length;
        }
        StrategySummary strat = n == 0 ? new StrategySummary(BUY_SCORE, COST_PER_SIDE, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0)
                : new StrategySummary(BUY_SCORE, COST_PER_SIDE, n, beat, sum[0] / n, sum[1] / n, sum[2] / n, sum[3] / n, sum[4] / n, sum[5] / n, sum[6] / n, sum[7] / n);
        return new Result(clock.instant(), n, totalBars, n == 0 ? 0 : minBars, maxBars, horizons, strat, excluded);
    }

    /** A maior variação absoluta de uma barra para a seguinte (fração). */
    static double largestOneBarMove(List<Candle> cs) {
        double worst = 0;
        for (int i = 1; i < cs.size(); i++) {
            double prev = cs.get(i - 1).close();
            if (prev > 0) worst = Math.max(worst, Math.abs(cs.get(i).close() / prev - 1));
        }
        return worst;
    }

    private static double[] closes(List<Candle> cs) {
        double[] c = new double[cs.size()];
        for (int i = 0; i < c.length; i++) c[i] = cs.get(i).close();
        return c;
    }

    /** A nota de cada barra a partir da barra {@code MIN_BARS}, usando só as barras até ela e o benchmark só até ela; {@code NaN} antes disso. */
    double[] scores(AssetHistory a) {
        List<Candle> cs = a.candles();
        double[] bench = a.benchmark();
        double[] out = new double[cs.size()];
        Arrays.fill(out, Double.NaN);
        for (int i = TimingEngine.MIN_BARS - 1; i < cs.size(); i++) {
            double[] b = bench == null ? null : Arrays.copyOf(bench, i + 1);
            out[i] = engine.assess(a.symbol(), cs.subList(0, i + 1), 0.0, b, a.periodsPerYear()).score();
        }
        return out;
    }

    static List<Observation> observations(double[] closes, double[] scores, int h) {
        List<Observation> out = new ArrayList<>();
        for (int i = 0; i + h < closes.length; i++) {
            if (Double.isNaN(scores[i])) continue;
            out.add(new Observation(scores[i], closes[i + h] / closes[i] - 1));
        }
        return out;
    }
}
