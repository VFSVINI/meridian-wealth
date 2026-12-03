package dev.meridianwealth.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class CandleGlitchesTest {
    private static List<Candle> series(double... closes) {
        List<Candle> out = new ArrayList<>();
        for (int i = 0; i < closes.length; i++) out.add(new Candle((i + 1) * 86_400_000L, closes[i], closes[i], closes[i], closes[i], 1));
        return out;
    }

    private static List<Double> closes(CandleGlitches.Cleaned c) { return c.candles().stream().map(Candle::close).toList(); }

    @Test void barsThatDropToAHundredthAndComeBackAreDroppedLikeTheRealXpml11() {
        CandleGlitches.Cleaned c = CandleGlitches.clean(series(110.1, 110.2, 1.07, 1.06, 1.07, 109.6, 109.0));
        assertThat(closes(c)).containsExactly(110.1, 110.2, 109.6, 109.0);
        assertThat(c.dropped()).isEqualTo(3);
    }

    @Test void aSingleSpikeThatRevertsIsDroppedToo() {
        assertThat(closes(CandleGlitches.clean(series(100, 101, 300, 102, 103)))).containsExactly(100.0, 101.0, 102.0, 103.0);
    }

    @Test void aPermanentLevelChangeIsKeptAsItCameAndBecomesTheNewLevel() {
        CandleGlitches.Cleaned c = CandleGlitches.clean(series(100, 101, 1.0, 1.01, 1.02, 1.03));
        assertThat(closes(c)).containsExactly(100.0, 101.0, 1.0, 1.01, 1.02, 1.03);
        assertThat(c.dropped()).isZero();
    }

    @Test void theMoveLimitIsStrictFiftyPercent() {
        assertThat(CandleGlitches.MAX_MOVE).isEqualTo(0.5);
        assertThat(CandleGlitches.clean(series(100, 150, 100, 100)).dropped()).as("exatamente +50% ainda é movimento válido").isZero();
        assertThat(CandleGlitches.clean(series(100, 151, 100, 100)).dropped()).isEqualTo(1);
        assertThat(CandleGlitches.clean(series(100, 50, 100, 100)).dropped()).as("exatamente -50% ainda é válido").isZero();
        assertThat(CandleGlitches.clean(series(100, 49, 100, 100)).dropped()).isEqualTo(1);
    }

    @Test void theReturnMustHappenWithinTheLookahead() {
        assertThat(CandleGlitches.LOOKAHEAD).isEqualTo(10);
        double[] ok = new double[12];
        java.util.Arrays.fill(ok, 1.0);
        ok[0] = 100;
        ok[11] = 100;   // a volta está 11 barras depois da primeira barra ruim (índice 1): dentro de 10 barras
        assertThat(CandleGlitches.clean(series(ok)).dropped()).isEqualTo(10);
        double[] late = new double[13];
        java.util.Arrays.fill(late, 1.0);
        late[0] = 100;
        late[12] = 100;   // 11 barras depois da primeira barra ruim: fora do alcance, vira mudança de patamar
        assertThat(CandleGlitches.clean(series(late)).dropped()).isZero();
    }

    @Test void theFirstBarsAreKeptBecauseThereIsNoLevelToCompareWith() {
        assertThat(closes(CandleGlitches.clean(series(1.0, 100, 101)))).as("sem patamar anterior, a primeira barra é o patamar").containsExactly(1.0, 100.0, 101.0);
        assertThat(CandleGlitches.clean(List.of()).candles()).isEmpty();
        assertThat(CandleGlitches.clean(series(5)).candles()).hasSize(1);
    }

    @Test void zeroOrNegativeClosesInsideAGlitchAreDroppedWhenTheSeriesRecovers() {
        assertThat(closes(CandleGlitches.clean(series(100, 0, 0, 101, 102)))).containsExactly(100.0, 101.0, 102.0);
    }

    @Test void cleaningNeverChangesTheInputAndKeepsTheOriginalBarObjectsAndOrder() {
        List<Candle> in = series(100, 1, 100, 101);
        List<Candle> copy = new ArrayList<>(in);
        CandleGlitches.Cleaned c = CandleGlitches.clean(in);
        assertThat(in).isEqualTo(copy);
        assertThat(c.candles()).containsExactly(in.get(0), in.get(2), in.get(3));
        assertThat(c.candles()).isSortedAccordingTo((a, b) -> Long.compare(a.time(), b.time()));
    }

    @Test void aCleanSeriesComesBackIdentical() {
        List<Candle> in = series(100, 102, 99, 105, 104);
        CandleGlitches.Cleaned c = CandleGlitches.clean(in);
        assertThat(c.candles()).isEqualTo(in);
        assertThat(c.dropped()).isZero();
    }
}
