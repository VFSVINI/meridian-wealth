package dev.meridianwealth.application;

import static org.assertj.core.api.Assertions.assertThat;

import dev.meridianwealth.domain.Candle;
import dev.meridianwealth.domain.TimingEngine;
import dev.meridianwealth.domain.validation.EngineValidation.Observation;
import dev.meridianwealth.domain.validation.EngineValidation.Verdict;
import dev.meridianwealth.testsupport.MutableClock;
import dev.meridianwealth.testsupport.SyntheticCandles;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class ValidationServiceTest {
    private static final Instant NOW = Instant.parse("2026-12-02T12:00:00Z");

    private static AssetHistory asset(String symbol, long seed, int bars) {
        return new AssetHistory(symbol, symbol + " nome", "Ação", 252, SyntheticCandles.series(seed, bars, 100, 0.2), null);
    }

    private static ValidationService service(List<AssetHistory> assets, MutableClock clock, AtomicInteger calls) {
        return new ValidationService(() -> {
            calls.incrementAndGet();
            return assets;
        }, new TimingEngine(), clock);
    }

    @Test void theScoreOfABarNeverDependsOnTheBarsThatCameAfterIt() {
        AssetHistory full = asset("A", 7, 320);
        AssetHistory truncated = new AssetHistory("A", "A nome", "Ação", 252, full.candles().subList(0, 250), null);
        ValidationService s = service(List.of(), new MutableClock(NOW), new AtomicInteger());
        double[] a = s.scores(full), b = s.scores(truncated);
        for (int i = 0; i < 250; i++) {
            if (i < TimingEngine.MIN_BARS - 1) assertThat(a[i]).isNaN();
            else assertThat(a[i]).as("barra " + i).isEqualTo(b[i]);
        }
        assertThat(b).hasSize(250);
    }

    @Test void theBenchmarkIsAlsoCutAtTheBarSoItCannotLeakTheFuture() {
        List<Candle> cs = SyntheticCandles.series(3, 300, 100, 0.2);
        double[] bench = new double[300];
        for (int i = 0; i < bench.length; i++) bench[i] = 100 + i * 0.1;
        double[] benchFuture = bench.clone();
        for (int i = 200; i < benchFuture.length; i++) benchFuture[i] = 1000 - i;   // o futuro do benchmark muda depois da barra 200
        ValidationService s = service(List.of(), new MutableClock(NOW), new AtomicInteger());
        double[] a = s.scores(new AssetHistory("A", "A", "Ação", 252, cs, bench)), b = s.scores(new AssetHistory("A", "A", "Ação", 252, cs, benchFuture));
        for (int i = TimingEngine.MIN_BARS - 1; i < 200; i++) assertThat(a[i]).as("barra " + i).isEqualTo(b[i]);
        boolean differsAfter = false;
        for (int i = 200; i < 300; i++) if (a[i] != b[i]) differsAfter = true;
        assertThat(differsAfter).as("o benchmark entra na nota depois que ele existe").isTrue();
    }

    @Test void observationsPairEachScoreWithTheReturnOverTheNextHBarsAndSkipBarsWithoutScore() {
        double[] closes = {100, 110, 121, 133.1, 146.41, 161.051};
        double[] scores = {Double.NaN, 10, 20, 30, 40, 50};
        List<Observation> o = ValidationService.observations(closes, scores, 2);
        assertThat(o).hasSize(3);   // barras 1, 2 e 3 têm nota e duas barras à frente
        assertThat(o.get(0).score()).isEqualTo(10);
        assertThat(o.get(0).forwardReturn()).isCloseTo(0.21, org.assertj.core.api.Assertions.within(1e-9));
        assertThat(o.get(2).score()).isEqualTo(30);
        assertThat(ValidationService.observations(closes, scores, 5)).hasSize(0);
        assertThat(ValidationService.observations(closes, scores, 4)).hasSize(1);
    }

    @Test void computesAllThreeHorizonsTheStrategySummaryAndCountsTheAssets() {
        ValidationService s = service(List.of(asset("A", 1, 400), asset("B", 2, 400), asset("C", 3, 400)), new MutableClock(NOW), new AtomicInteger());
        ValidationService.Result r = s.compute();
        assertThat(r.assets()).isEqualTo(3);
        assertThat(r.horizons()).extracting(h -> h.horizon()).containsExactly(5, 20, 60);
        assertThat(r.horizons()).allSatisfy(h -> {
            assertThat(h.n()).isGreaterThan(500);
            assertThat(h.bands()).hasSize(5);
            assertThat(h.verdict()).isNotNull();
        });
        assertThat(r.strategy().assets()).isEqualTo(3);
        assertThat(r.strategy().buyScore()).isEqualTo(40.0);
        assertThat(r.strategy().costPerSide()).isEqualTo(0.001);
        assertThat(r.strategy().meanExposure()).isBetween(0.0, 1.0);
        assertThat(r.strategy().beatBuyHold()).isBetween(0, 3);
        assertThat(r.firstBars()).isEqualTo(400);
        assertThat(r.lastBars()).isEqualTo(400);
        assertThat(r.excluded()).isEmpty();
        assertThat(r.computedAt()).isEqualTo(NOW);
    }

    @Test void anAssetWithTooFewBarsIsSkippedAndAnAssetWithASuspiciousJumpIsExcludedWithTheReason() {
        List<Candle> jumpy = new ArrayList<>(SyntheticCandles.series(5, 400, 100, 0.2));
        Candle c = jumpy.get(200);
        for (int i = 200; i < jumpy.size(); i++) {
            Candle x = jumpy.get(i);
            jumpy.set(i, new Candle(x.time(), x.open() * 100, x.high() * 100, x.low() * 100, x.close() * 100, x.volume()));   // salto de 100x numa barra, como um grupamento sem ajuste
        }
        List<AssetHistory> assets = List.of(asset("OK", 1, 400), asset("CURTO", 2, 100), new AssetHistory("SALTO", "Salto", "FII", 252, jumpy, null));
        ValidationService.Result r = service(assets, new MutableClock(NOW), new AtomicInteger()).compute();
        assertThat(r.assets()).as("só o OK entra: o curto não tem barras para a nota e o outro foi excluído").isEqualTo(1);
        assertThat(r.excluded()).hasSize(1);
        assertThat(r.excluded().get(0).symbol()).isEqualTo("SALTO");
        assertThat(r.excluded().get(0).reason()).contains("desdobramento ou grupamento").contains("%");
        assertThat(c).isNotNull();
    }

    @Test void theLargestOneBarMoveIsTheAbsoluteChangeAndTheLimitIsStrict() {
        List<Candle> up = List.of(candle(1, 100), candle(2, 150), candle(3, 150));
        List<Candle> down = List.of(candle(1, 100), candle(2, 40), candle(3, 41));
        assertThat(ValidationService.largestOneBarMove(up)).isCloseTo(0.5, org.assertj.core.api.Assertions.within(1e-12));
        assertThat(ValidationService.largestOneBarMove(down)).isCloseTo(0.6, org.assertj.core.api.Assertions.within(1e-12));
        assertThat(ValidationService.largestOneBarMove(List.of(candle(1, 100)))).isZero();
        assertThat(ValidationService.largestOneBarMove(List.of())).isZero();
        assertThat(ValidationService.MAX_ONE_BAR_MOVE).isEqualTo(0.5);
        ValidationService.Result atLimit = service(List.of(new AssetHistory("L", "L", "Ação", 252, flatWithMove(400, 0.5), null)), new MutableClock(NOW), new AtomicInteger()).compute();
        assertThat(atLimit.excluded()).as("exatamente 50% ainda entra").isEmpty();
        ValidationService.Result over = service(List.of(new AssetHistory("L", "L", "Ação", 252, flatWithMove(400, 0.51), null)), new MutableClock(NOW), new AtomicInteger()).compute();
        assertThat(over.excluded()).hasSize(1);
    }

    @Test void canonicalTextIsStableOmitsTheComputeTimeAndChangesWhenTheNumbersChange() {
        ValidationService s = service(List.of(asset("A", 1, 400), asset("B", 2, 400)), new MutableClock(NOW), new AtomicInteger());
        ValidationService.Result r = s.compute();
        String c = ValidationService.canonical(r);
        assertThat(c).isEqualTo(ValidationService.canonical(s.compute())).startsWith("assets=2;bars=400-400;h5:n=").contains(";h20:").contains(";h60:").contains(";strategy=2,");
        assertThat(c).doesNotContain("2026-12-02");
        ValidationService.Result other = service(List.of(asset("A", 1, 400), asset("C", 9, 400)), new MutableClock(NOW), new AtomicInteger()).compute();
        assertThat(ValidationService.canonical(other)).isNotEqualTo(c);
    }

    @Test void everyNewResultIsHandedToTheListenerAndAListenerFailureNeverHidesTheResult() throws Exception {
        java.util.concurrent.atomic.AtomicReference<ValidationService.Result> seen = new java.util.concurrent.atomic.AtomicReference<>();
        ValidationService ok = new ValidationService(() -> List.of(asset("A", 1, 400)), new TimingEngine(), new MutableClock(NOW), seen::set);
        ok.view();
        waitReady(ok);
        waitUntil(() -> seen.get() != null);
        assertThat(seen.get()).isNotNull();
        ValidationService bad = new ValidationService(() -> List.of(asset("A", 1, 400)), new TimingEngine(), new MutableClock(NOW), r -> { throw new IllegalStateException("selo fora"); });
        bad.view();
        assertThat(waitReady(bad).result()).as("o resultado aparece mesmo se o selo falhou").isNotNull();
    }

    @Test void theHeavyComputationRunsOnLowPriorityDaemonPlatformThreadsNeverOnVirtualOnes() throws Exception {
        java.util.concurrent.atomic.AtomicReference<Thread> seen = new java.util.concurrent.atomic.AtomicReference<>();
        ValidationService s = new ValidationService(() -> List.of(asset("A", 1, 400)), new TimingEngine(), new MutableClock(NOW), r -> seen.set(Thread.currentThread()));
        s.view();
        waitReady(s);
        waitUntil(() -> seen.get() != null);
        Thread t = seen.get();
        assertThat(t.isVirtual()).as("virtual não é preemptada e travava o servidor inteiro").isFalse();
        assertThat(t.isDaemon()).isTrue();
        assertThat(t.getName()).isEqualTo("validation-compute");
        assertThat(t.getPriority()).isEqualTo(Thread.MIN_PRIORITY);
        Thread w = ValidationService.workerThread(() -> { });
        assertThat(w.isVirtual()).isFalse();
        assertThat(w.isDaemon()).isTrue();
        assertThat(w.getPriority()).isEqualTo(Thread.MIN_PRIORITY);
        assertThat(w.getName()).startsWith("validation-worker-");
        assertThat(ValidationService.workers()).isBetween(1, 2);
    }

    private static Candle candle(int day, double close) { return new Candle(day * 86_400_000L, close, close, close, close, 1); }

    private static List<Candle> flatWithMove(int n, double move) {
        List<Candle> out = new ArrayList<>();
        for (int i = 0; i < n; i++) out.add(candle(i + 1, i < 300 ? 100 + (i % 7) * 0.1 : 100 * (1 + move) + (i % 7) * 0.1));
        return out;
    }

    @Test void theFirstVisitGetsComputingThenTheResultAndItIsCachedForAnHour() throws Exception {
        MutableClock clock = new MutableClock(NOW);
        AtomicInteger calls = new AtomicInteger();
        ValidationService s = service(List.of(asset("A", 1, 400), asset("B", 2, 400)), clock, calls);
        ValidationService.View first = s.view();
        assertThat(first.result()).isNull();
        assertThat(first.computing()).isTrue();
        ValidationService.View ready = waitReady(s);
        assertThat(ready.result()).isNotNull();
        assertThat(ready.result().assets()).isEqualTo(2);
        clock.advance(Duration.ofMinutes(59));
        s.view();
        Thread.sleep(300);
        assertThat(calls.get()).as("dentro de uma hora não refaz").isEqualTo(1);
        clock.advance(Duration.ofMinutes(2));
        ValidationService.View stale = s.view();
        assertThat(stale.result()).as("vencido: devolve o antigo enquanto refaz").isNotNull();
        waitUntil(() -> calls.get() == 2);
        assertThat(calls.get()).isEqualTo(2);
    }

    @Test void aFailingSourceDoesNotBreakTheViewAndIsNotRetriedForTwoMinutes() throws Exception {
        MutableClock clock = new MutableClock(NOW);
        AtomicInteger calls = new AtomicInteger();
        ValidationService s = new ValidationService(() -> {
            calls.incrementAndGet();
            throw new IllegalStateException("fonte fora");
        }, new TimingEngine(), clock);
        s.view();
        waitUntil(() -> calls.get() == 1 && !s.view().computing());
        ValidationService.View v = s.view();
        assertThat(v.result()).isNull();
        assertThat(v.computing()).isFalse();
        int before = calls.get();
        clock.advance(Duration.ofMinutes(1));
        s.view();
        Thread.sleep(200);
        assertThat(calls.get()).as("espera de 2 minutos").isEqualTo(before);
        clock.advance(Duration.ofMinutes(2));
        s.view();
        waitUntil(() -> calls.get() == before + 1);
        assertThat(calls.get()).isEqualTo(before + 1);
    }

    @Test void withNoAssetsTheResultIsEmptyAndHonestAboutIt() {
        ValidationService.Result r = service(List.of(), new MutableClock(NOW), new AtomicInteger()).compute();
        assertThat(r.assets()).isZero();
        assertThat(r.horizons()).allSatisfy(h -> {
            assertThat(h.n()).isZero();
            assertThat(h.verdict()).isEqualTo(Verdict.TOO_FEW);
        });
        assertThat(r.strategy().assets()).isZero();
    }

    private static ValidationService.View waitReady(ValidationService s) throws InterruptedException {
        for (int i = 0; i < 200; i++) {
            ValidationService.View v = s.view();
            if (v.result() != null) return v;
            Thread.sleep(50);
        }
        throw new AssertionError("o cálculo não terminou");
    }

    private static void waitUntil(java.util.function.BooleanSupplier c) throws InterruptedException {
        for (int i = 0; i < 200 && !c.getAsBoolean(); i++) Thread.sleep(50);
    }
}
