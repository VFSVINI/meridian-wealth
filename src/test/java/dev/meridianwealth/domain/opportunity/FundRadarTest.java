package dev.meridianwealth.domain.opportunity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import dev.meridianwealth.domain.opportunity.FundRadar.Factor;
import dev.meridianwealth.domain.opportunity.FundRadar.Metrics;
import dev.meridianwealth.domain.opportunity.FundRadar.Verdict;
import dev.meridianwealth.domain.opportunity.OpportunityRadar.Horizon;
import dev.meridianwealth.domain.suitability.InvestorProfile;
import java.util.Arrays;
import org.junit.jupiter.api.Test;

class FundRadarTest {
    private static final Metrics GOOD = new Metrics(0.17, 0.14, "CDI", 0.01, 0.005, 1.5, 12, 0.008, 5e8, 8000L);
    private static final Metrics NONE = new Metrics(null, null, null, null, null, null, null, null, null, null);

    @Test void everyWeightRowSumsTo100AndHorizonShiftsNeverGoNegative() {
        for (InvestorProfile p : InvestorProfile.values())
            for (Horizon h : Horizon.values()) {
                int[] w = FundRadar.weights(p, h);
                assertThat(Arrays.stream(w).sum()).as(p + "/" + h).isEqualTo(100);
                assertThat(Arrays.stream(w).min().getAsInt()).isPositive();
            }
    }

    @Test void factorScoresFollowThePublishedAnchors() {
        assertThat(FundRadar.excess(new Metrics(0.14, 0.14, "CDI", null, null, null, null, null, null, null))).isCloseTo(0.5, within(1e-9));
        assertThat(FundRadar.excess(new Metrics(0.24, 0.14, "CDI", null, null, null, null, null, null, null))).isCloseTo(1.0, within(1e-9));
        assertThat(FundRadar.excess(new Metrics(0.04, 0.14, "CDI", null, null, null, null, null, null, null))).isCloseTo(0.0, within(1e-9));
        assertThat(FundRadar.risk(new Metrics(null, null, null, 0.0, 0.0, null, null, null, null, null))).isCloseTo(1.0, within(1e-9));
        assertThat(FundRadar.risk(new Metrics(null, null, null, 0.30, 0.30, null, null, null, null, null))).isCloseTo(0.0, within(1e-9));
        assertThat(FundRadar.risk(new Metrics(null, null, null, 0.15, 0.0, null, null, null, null, null))).isCloseTo(0.75, within(1e-9));
        assertThat(FundRadar.returnRisk(new Metrics(null, null, null, null, null, -0.5, null, null, null, null))).isCloseTo(0.0, within(1e-9));
        assertThat(FundRadar.returnRisk(new Metrics(null, null, null, null, null, 2.0, null, null, null, null))).isCloseTo(1.0, within(1e-9));
        assertThat(FundRadar.consistency(new Metrics(null, null, null, null, null, null, 12, 0.0, null, null))).isCloseTo(1.0, within(1e-9));
        assertThat(FundRadar.consistency(new Metrics(null, null, null, null, null, null, 0, -0.05, null, null))).isCloseTo(0.0, within(1e-9));
        assertThat(FundRadar.consistency(new Metrics(null, null, null, null, null, null, 6, -0.025, null, null))).isCloseTo(0.5, within(1e-9));
        assertThat(FundRadar.size(new Metrics(null, null, null, null, null, null, null, null, 1e6, 10L))).isCloseTo(0.0, within(1e-9));
        assertThat(FundRadar.size(new Metrics(null, null, null, null, null, null, null, null, 1e9, 10_000L))).isCloseTo(1.0, within(1e-9));
        assertThat(FundRadar.size(new Metrics(null, null, null, null, null, null, null, null, 1e9, null))).isCloseTo(1.0, within(1e-9));
        assertThat(FundRadar.size(new Metrics(null, null, null, null, null, null, null, null, null, null))).isNull();
    }

    @Test void aSolidFundIsFavorableWithOnlyPositiveReasons() {
        FundRadar.Reading r = FundRadar.read(GOOD, InvestorProfile.MODERATE, Horizon.YEAR);
        assertThat(r.verdict()).isEqualTo(Verdict.FAVORABLE);
        assertThat(r.score()).isGreaterThanOrEqualTo(FundRadar.FAVORABLE_FROM);
        assertThat(r.missing()).isEmpty();
        assertThat(r.coverage()).isEqualTo(100);
        assertThat(r.factors().stream().mapToInt(FundRadar.FactorScore::weight).sum()).isBetween(99, 101);
        assertThat(r.reasons()).isNotEmpty().allSatisfy(x -> assertThat(x.positive()).isTrue());
        assertThat(r.reasons().get(0).text()).contains("17,0%").contains("14,0%").contains("CDI");
    }

    @Test void aWeakFundGetsWaitAndTheReasonsAgainstWithRealNumbers() {
        Metrics bad = new Metrics(0.05, 0.14, "CDI", 0.25, 0.25, -0.4, 4, -0.04, 2e6, 12L);
        FundRadar.Reading r = FundRadar.read(bad, InvestorProfile.AGGRESSIVE, Horizon.YEAR);
        assertThat(r.verdict()).isEqualTo(Verdict.WAIT);
        assertThat(r.score()).isLessThan(FundRadar.WATCH_FROM);
        assertThat(r.reasons()).isNotEmpty().allSatisfy(x -> assertThat(x.positive()).isFalse());
        assertThat(r.reasons().stream().map(FundRadar.Reason::text)).anyMatch(t -> t.contains("5,0%") && t.contains("abaixo do benchmark"));
    }

    @Test void volatilityAboveTheProfileCapIsOutOfProfileWhateverTheScore() {
        Metrics volatile_ = new Metrics(0.30, 0.14, "CDI", 0.20, 0.02, 1.5, 12, 0.0, 5e8, 8000L);
        assertThat(FundRadar.read(volatile_, InvestorProfile.CONSERVATIVE, Horizon.YEAR).verdict()).isEqualTo(Verdict.OUT_OF_PROFILE);
        assertThat(FundRadar.read(volatile_, InvestorProfile.MODERATE, Horizon.YEAR).verdict()).isEqualTo(Verdict.OUT_OF_PROFILE);
        assertThat(FundRadar.read(volatile_, InvestorProfile.BOLD, Horizon.YEAR).verdict()).isNotEqualTo(Verdict.OUT_OF_PROFILE);
        assertThat(FundRadar.read(volatile_, InvestorProfile.AGGRESSIVE, Horizon.YEAR).verdict()).isNotEqualTo(Verdict.OUT_OF_PROFILE);
        assertThat(FundRadar.volatilityCap(InvestorProfile.AGGRESSIVE)).isNull();
        assertThat(FundRadar.volatilityCap(InvestorProfile.MODERATE)).isEqualTo(0.12);
    }

    @Test void missingFactorsAreLeftOutAndNeverScoredAsZero() {
        Metrics noBench = new Metrics(0.17, null, null, 0.01, 0.005, 1.5, 12, 0.008, 5e8, 8000L);
        FundRadar.Reading r = FundRadar.read(noBench, InvestorProfile.MODERATE, Horizon.YEAR);
        assertThat(r.missing()).containsExactly(Factor.EXCESS);
        assertThat(r.factors().get(0).score()).isNull();
        assertThat(r.factors().get(0).weight()).isZero();
        assertThat(r.coverage()).isEqualTo(78);
        assertThat(r.verdict()).isEqualTo(Verdict.FAVORABLE);
        assertThat(r.factors().stream().mapToInt(FundRadar.FactorScore::weight).sum()).isBetween(99, 101);
    }

    @Test void tooLittleDataIsInsufficientNotAScore() {
        FundRadar.Reading none = FundRadar.read(NONE, InvestorProfile.MODERATE, Horizon.YEAR);
        assertThat(none.verdict()).isEqualTo(Verdict.INSUFFICIENT);
        assertThat(none.score()).isNull();
        assertThat(none.missing()).hasSize(5);
        assertThat(none.reasons()).isEmpty();
        Metrics sizeOnly = new Metrics(null, null, null, null, null, null, null, null, 5e8, 8000L);
        assertThat(FundRadar.read(sizeOnly, InvestorProfile.MODERATE, Horizon.YEAR).verdict()).isEqualTo(Verdict.INSUFFICIENT);
        Metrics half = new Metrics(null, null, null, 0.02, 0.01, 1.0, null, null, null, null);
        FundRadar.Reading r = FundRadar.read(half, InvestorProfile.MODERATE, Horizon.YEAR);
        assertThat(r.coverage()).isEqualTo(48);
        assertThat(r.verdict()).isEqualTo(Verdict.INSUFFICIENT);
        Metrics enough = new Metrics(null, null, null, 0.02, 0.01, 1.0, 12, 0.0, null, null);
        assertThat(FundRadar.read(enough, InvestorProfile.MODERATE, Horizon.YEAR).coverage()).isEqualTo(68);
    }

    @Test void horizonMovesTheWeights() {
        assertThat(FundRadar.weights(InvestorProfile.MODERATE, Horizon.LONG)[0]).isEqualTo(28);
        assertThat(FundRadar.weights(InvestorProfile.MODERATE, Horizon.SHORT)[3]).isEqualTo(26);
    }

    @Test void middleScoresGiveNoReasonAndTheVerdictCutsAreInclusive() {
        Metrics mid = new Metrics(0.14, 0.14, "CDI", null, null, null, null, null, null, null);
        assertThat(FundRadar.read(mid, InvestorProfile.MODERATE, Horizon.YEAR).reasons()).isEmpty();
        assertThat(FundRadar.FAVORABLE_FROM).isEqualTo(65);
        assertThat(FundRadar.WATCH_FROM).isEqualTo(45);
    }
}
