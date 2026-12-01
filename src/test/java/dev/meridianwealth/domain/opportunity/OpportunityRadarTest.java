package dev.meridianwealth.domain.opportunity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import dev.meridianwealth.domain.Assessment;
import dev.meridianwealth.domain.Phase;
import dev.meridianwealth.domain.Regime;
import dev.meridianwealth.domain.RiskClass;
import dev.meridianwealth.domain.Signal;
import dev.meridianwealth.domain.opportunity.OpportunityRadar.Factor;
import dev.meridianwealth.domain.opportunity.OpportunityRadar.Horizon;
import dev.meridianwealth.domain.opportunity.OpportunityRadar.Reading;
import dev.meridianwealth.domain.opportunity.OpportunityRadar.Verdict;
import dev.meridianwealth.domain.suitability.InvestorProfile;
import java.util.List;
import org.junit.jupiter.api.Test;

class OpportunityRadarTest {
    /** Avaliação sintética só com as métricas que o radar lê; o resto não importa. */
    private static Assessment a(double z, double rsi, double rel, double vol, double dd, double sharpe, double rr) {
        return new Assessment("X", 10, 0, Signal.values()[0], Phase.values()[0], Regime.values()[0], 50, RiskClass.MEDIUM, z, 50, rsi, 0, vol, dd, sharpe, 0.03, 0.1, 10, 9, 10, 8, 12, 14, 0.1, 0.05,
                rr, 0, 0.1, rel, 1, List.of(), null, 252);
    }

    @Test void everyProfileAndHorizonHasWeightsThatSumToOneHundredAndNeverGoNegative() {
        for (InvestorProfile p : InvestorProfile.values()) {
            for (Horizon h : Horizon.values()) {
                int[] w = OpportunityRadar.weights(p, h);
                assertThat(w).hasSize(Factor.values().length);
                assertThat(java.util.Arrays.stream(w).sum()).as(p + "/" + h).isEqualTo(100);
                assertThat(java.util.Arrays.stream(w).min().orElse(-1)).isGreaterThanOrEqualTo(2);
            }
        }
        assertThat(OpportunityRadar.weightMap(InvestorProfile.MODERATE, Horizon.YEAR)).containsEntry(Factor.RISK, 20).containsEntry(Factor.PRICE, 20);
    }

    @Test void theHorizonShiftsWeightFromPriceAndRiskToStrengthAndMomentumForTheShortTermAndTheOtherWayForTheLongTerm() {
        int[] year = OpportunityRadar.weights(InvestorProfile.MODERATE, Horizon.YEAR), shortT = OpportunityRadar.weights(InvestorProfile.MODERATE, Horizon.SHORT),
                longT = OpportunityRadar.weights(InvestorProfile.MODERATE, Horizon.LONG);
        assertThat(shortT[Factor.STRENGTH.ordinal()]).isEqualTo(year[Factor.STRENGTH.ordinal()] + 8);
        assertThat(shortT[Factor.MOMENTUM.ordinal()]).isEqualTo(year[Factor.MOMENTUM.ordinal()] + 8);
        assertThat(shortT[Factor.PRICE.ordinal()]).isEqualTo(year[Factor.PRICE.ordinal()] - 8);
        assertThat(shortT[Factor.RISK.ordinal()]).isEqualTo(year[Factor.RISK.ordinal()] - 8);
        assertThat(longT[Factor.PRICE.ordinal()]).isEqualTo(year[Factor.PRICE.ordinal()] + 8);
        assertThat(longT[Factor.RISK.ordinal()]).isEqualTo(year[Factor.RISK.ordinal()] + 8);
        assertThat(longT[Factor.STRENGTH.ordinal()]).isEqualTo(year[Factor.STRENGTH.ordinal()] - 8);
        assertThat(longT[Factor.MOMENTUM.ordinal()]).isEqualTo(year[Factor.MOMENTUM.ordinal()] - 8);
        assertThat(shortT[Factor.RETURN_RISK.ordinal()]).isEqualTo(year[Factor.RETURN_RISK.ordinal()]);
        assertThat(shortT[Factor.ASYMMETRY.ordinal()]).isEqualTo(year[Factor.ASYMMETRY.ordinal()]);
    }

    @Test void eachFactorScoreHitsItsPublishedAnchorsAndStaysInsideZeroAndOne() {
        assertThat(OpportunityRadar.price(-2)).isEqualTo(1.0);
        assertThat(OpportunityRadar.price(0)).isEqualTo(0.5);
        assertThat(OpportunityRadar.price(2)).isZero();
        assertThat(OpportunityRadar.price(-9)).isEqualTo(1.0);
        assertThat(OpportunityRadar.price(9)).isZero();
        assertThat(OpportunityRadar.strength(45)).isEqualTo(1.0);
        assertThat(OpportunityRadar.strength(0)).isZero();
        assertThat(OpportunityRadar.strength(90)).isZero();
        assertThat(OpportunityRadar.strength(67.5)).isCloseTo(0.5, within(1e-12));
        assertThat(OpportunityRadar.momentum(0)).isEqualTo(0.5);
        assertThat(OpportunityRadar.momentum(0.2)).isEqualTo(1.0);
        assertThat(OpportunityRadar.momentum(-0.2)).isZero();
        assertThat(OpportunityRadar.momentum(0.5)).isEqualTo(1.0);
        assertThat(OpportunityRadar.risk(0, 0)).isEqualTo(1.0);
        assertThat(OpportunityRadar.risk(0.6, 0.5)).isZero();
        assertThat(OpportunityRadar.risk(0.3, 0)).isCloseTo(0.75, within(1e-12));
        assertThat(OpportunityRadar.risk(0, 0.25)).isCloseTo(0.75, within(1e-12));
        assertThat(OpportunityRadar.returnRisk(-0.5)).isZero();
        assertThat(OpportunityRadar.returnRisk(2)).isEqualTo(1.0);
        assertThat(OpportunityRadar.returnRisk(0.75)).isCloseTo(0.5, within(1e-12));
        assertThat(OpportunityRadar.asymmetry(3)).isEqualTo(1.0);
        assertThat(OpportunityRadar.asymmetry(1.5)).isEqualTo(0.5);
        assertThat(OpportunityRadar.asymmetry(-2)).isZero();
        assertThat(OpportunityRadar.price(Double.NaN)).as("métrica que falta nunca vira nota boa").isZero();
    }

    @Test void theBestPossibleAssetScoresOneHundredAndTheWorstZero() {
        Reading best = OpportunityRadar.read(a(-2, 45, 0.2, 0, 0, 2, 3), InvestorProfile.AGGRESSIVE, Horizon.YEAR);
        assertThat(best.score()).isEqualTo(100);
        assertThat(best.verdict()).isEqualTo(Verdict.FAVORABLE);
        Reading worst = OpportunityRadar.read(a(2, 90, -0.2, 0.6, 0.5, -0.5, 0), InvestorProfile.AGGRESSIVE, Horizon.YEAR);
        assertThat(worst.score()).isZero();
        assertThat(worst.verdict()).isEqualTo(Verdict.WAIT);
    }

    @Test void theVerdictCutsAreClosedAtSixtyFiveAndFortyFiveAndRoundingIsToTheNearestPoint() {
        // agressivo, 1 ano: pesos 15, 12, 28, 12, 17, 16. Preço, força e momento no máximo valem 55; o resto sai da assimetria.
        Reading at65 = OpportunityRadar.read(a(-2, 45, 0.2, 0.6, 0.5, -0.5, 1.875), InvestorProfile.AGGRESSIVE, Horizon.YEAR);
        assertThat(at65.score()).isEqualTo(65);
        assertThat(at65.verdict()).isEqualTo(Verdict.FAVORABLE);
        Reading at64 = OpportunityRadar.read(a(-2, 45, 0.2, 0.6, 0.5, -0.5, 1.7), InvestorProfile.AGGRESSIVE, Horizon.YEAR);
        assertThat(at64.score()).isEqualTo(64);
        assertThat(at64.verdict()).isEqualTo(Verdict.WATCH);
        // preço (15) e momento (28) no máximo valem 43; mais a assimetria
        Reading at45 = OpportunityRadar.read(a(-2, 90, 0.2, 0.6, 0.5, -0.5, 0.375), InvestorProfile.AGGRESSIVE, Horizon.YEAR);
        assertThat(at45.score()).isEqualTo(45);
        assertThat(at45.verdict()).isEqualTo(Verdict.WATCH);
        Reading at44 = OpportunityRadar.read(a(-2, 90, 0.2, 0.6, 0.5, -0.5, 0.15), InvestorProfile.AGGRESSIVE, Horizon.YEAR);
        assertThat(at44.score()).isEqualTo(44);
        assertThat(at44.verdict()).isEqualTo(Verdict.WAIT);
    }

    @Test void anAssetMoreVolatileThanTheProfileCapIsOutOfProfileWhateverItsScoreAndTheAggressiveProfileHasNoCap() {
        assertThat(OpportunityRadar.volatilityCap(InvestorProfile.CONSERVATIVE)).isEqualTo(0.25);
        assertThat(OpportunityRadar.volatilityCap(InvestorProfile.MODERATE)).isEqualTo(0.45);
        assertThat(OpportunityRadar.volatilityCap(InvestorProfile.BOLD)).isEqualTo(0.70);
        assertThat(OpportunityRadar.volatilityCap(InvestorProfile.AGGRESSIVE)).isNull();
        Assessment hot = a(-2, 45, 0.2, 0.5, 0.1, 2, 3);
        Reading mod = OpportunityRadar.read(hot, InvestorProfile.MODERATE, Horizon.YEAR);
        assertThat(mod.verdict()).isEqualTo(Verdict.OUT_OF_PROFILE);
        assertThat(mod.score()).as("a nota continua calculada").isGreaterThan(65);
        assertThat(mod.volCap()).isEqualTo(0.45);
        assertThat(OpportunityRadar.read(hot, InvestorProfile.BOLD, Horizon.YEAR).verdict()).isEqualTo(Verdict.FAVORABLE);
        assertThat(OpportunityRadar.read(a(-2, 45, 0.2, 0.45, 0.1, 2, 3), InvestorProfile.MODERATE, Horizon.YEAR).verdict()).as("no teto exato ainda está no perfil").isNotEqualTo(Verdict.OUT_OF_PROFILE);
        assertThat(OpportunityRadar.read(a(-2, 45, 0.2, 0.95, 0.1, 2, 3), InvestorProfile.AGGRESSIVE, Horizon.YEAR).verdict()).isEqualTo(Verdict.FAVORABLE);
        assertThat(OpportunityRadar.read(a(-2, 45, 0.2, 0.95, 0.1, 2, 3), InvestorProfile.AGGRESSIVE, Horizon.YEAR).volCap()).isNull();
    }

    @Test void theProfileChangesWhichAssetLooksBetterCalmAndSolidForTheConservativeFastAndAsymmetricForTheAggressive() {
        Assessment calm = a(0.5, 50, 0, 0.12, 0.08, 0.3, 1);
        Assessment fast = a(1, 60, 0.15, 0.4, 0.3, 1.2, 3);
        assertThat(OpportunityRadar.read(calm, InvestorProfile.CONSERVATIVE, Horizon.YEAR).score()).isGreaterThan(OpportunityRadar.read(fast, InvestorProfile.CONSERVATIVE, Horizon.YEAR).score());
        assertThat(OpportunityRadar.read(fast, InvestorProfile.AGGRESSIVE, Horizon.YEAR).score()).isGreaterThan(OpportunityRadar.read(calm, InvestorProfile.AGGRESSIVE, Horizon.YEAR).score());
    }

    @Test void theHorizonChangesTheScoreOfAnAssetThatIsCheapButWeak() {
        Assessment cheapWeak = a(-1.5, 30, -0.1, 0.2, 0.1, 0.5, 2);
        int shortScore = OpportunityRadar.read(cheapWeak, InvestorProfile.MODERATE, Horizon.SHORT).score(), longScore = OpportunityRadar.read(cheapWeak, InvestorProfile.MODERATE, Horizon.LONG).score();
        assertThat(longScore).as("barato e fraco pesa mais no longo prazo").isGreaterThan(shortScore);
    }

    @Test void strongestAndWeakestFactorsIgnoreFactorsWithLittleWeightAndTheFactorListFollowsTheEnumOrder() {
        Reading r = OpportunityRadar.read(a(-2, 90, 0.2, 0.1, 0.05, 0, 3), InvestorProfile.MODERATE, Horizon.YEAR);
        assertThat(r.factors()).extracting(OpportunityRadar.FactorScore::factor).containsExactly(Factor.values());
        assertThat(r.weakest()).as("RSI 90 é a pior nota entre os fatores de peso").isEqualTo(Factor.STRENGTH);
        assertThat(r.strongest()).isIn(Factor.PRICE, Factor.MOMENTUM, Factor.ASYMMETRY);
        assertThat(r.factors().get(Factor.RISK.ordinal()).raw2()).as("o risco carrega a queda máxima").isEqualTo(0.05);
        assertThat(r.factors().get(Factor.PRICE.ordinal()).raw2()).isNull();
        assertThat(r.factors().stream().mapToInt(OpportunityRadar.FactorScore::weight).sum()).isEqualTo(100);
        // com o peso da força abaixo de 10 (longo prazo, perfil conservador: 10 - 8 = 2), ela nunca é apontada
        Reading lowWeight = OpportunityRadar.read(a(-2, 90, 0.2, 0.1, 0.05, 0, 3), InvestorProfile.CONSERVATIVE, Horizon.LONG);
        assertThat(lowWeight.weakest()).isNotEqualTo(Factor.STRENGTH);
    }
}
