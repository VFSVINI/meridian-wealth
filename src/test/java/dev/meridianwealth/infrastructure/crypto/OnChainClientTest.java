package dev.meridianwealth.infrastructure.crypto;

import static dev.meridianwealth.testsupport.FixtureHttpGateway.resource;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.meridianwealth.application.port.OnChainPort;
import java.io.IOException;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Parsers contra respostas reais do DeFiLlama gravadas em 2026-12-02. */
class OnChainClientTest {
    @Test void realStablecoinsKeepOnlyDollarPegsSortedBySupplyWithTheLargestOnTop() throws IOException {
        OnChainPort.Stablecoins s = OnChainClient.parseStablecoins(resource("/fixtures/onchain/stablecoins.json"));
        assertThat(s.top()).hasSize(OnChainClient.TOP_STABLES);
        assertThat(s.top().get(0).symbol()).isEqualTo("USDT");
        assertThat(s.top()).isSortedAccordingTo((a, b) -> Double.compare(b.supplyUsd(), a.supplyUsd()));
        assertThat(s.totalUsd()).isGreaterThanOrEqualTo(s.top().stream().mapToDouble(OnChainPort.Stablecoin::supplyUsd).sum());
        assertThat(s.count()).isBetween(OnChainClient.TOP_STABLES, 15);
        assertThat(s.totalChange7d()).as("semana a semana a oferta não muda dezenas de por cento").isBetween(-0.2, 0.2);
    }

    @Test void changesAreNullWhenTheComparisonPointIsMissingNeverZero() throws IOException {
        String json = "{\"peggedAssets\":[{\"name\":\"X\",\"symbol\":\"X\",\"pegType\":\"peggedUSD\",\"circulating\":{\"peggedUSD\":100},\"circulatingPrevDay\":{\"peggedUSD\":0}},"
                + "{\"name\":\"Euro\",\"symbol\":\"E\",\"pegType\":\"peggedEUR\",\"circulating\":{\"peggedEUR\":900}},{\"name\":\"Sem\",\"symbol\":\"S\",\"pegType\":\"peggedUSD\",\"circulating\":{}}]}";
        OnChainPort.Stablecoins s = OnChainClient.parseStablecoins(json);
        assertThat(s.count()).as("euro e moeda sem circulante ficam de fora").isEqualTo(1);
        assertThat(s.totalUsd()).isEqualTo(100.0);
        assertThat(s.top().get(0).change1d()).isNull();
        assertThat(s.top().get(0).change7d()).isNull();
        assertThat(s.totalChange7d()).isNull();
    }

    @Test void totalChangeComparesOnlyCoinsThatHaveTheWeekBefore() throws IOException {
        String json = "{\"peggedAssets\":[{\"name\":\"A\",\"symbol\":\"A\",\"pegType\":\"peggedUSD\",\"circulating\":{\"peggedUSD\":110},\"circulatingPrevWeek\":{\"peggedUSD\":100}},"
                + "{\"name\":\"B\",\"symbol\":\"B\",\"pegType\":\"peggedUSD\",\"circulating\":{\"peggedUSD\":1000}}]}";
        OnChainPort.Stablecoins s = OnChainClient.parseStablecoins(json);
        assertThat(s.totalUsd()).isEqualTo(1110.0);
        assertThat(s.totalChange7d()).as("a moeda B não tem a semana anterior e não distorce a variação").isCloseTo(0.10, org.assertj.core.api.Assertions.within(1e-9));
    }

    @Test void realChainsAreSortedByTvlAndLimited() throws IOException {
        List<OnChainPort.ChainTvl> c = OnChainClient.parseChains(resource("/fixtures/onchain/chains.json"));
        assertThat(c).hasSize(OnChainClient.TOP_CHAINS);
        assertThat(c.get(0).name()).isEqualTo("Ethereum");
        assertThat(c).isSortedAccordingTo((a, b) -> Double.compare(b.tvlUsd(), a.tvlUsd()));
        assertThat(c).allSatisfy(x -> assertThat(x.tvlUsd()).isPositive());
    }

    @Test void chainsWithoutTvlAreSkippedAndUnexpectedShapesAreRejected() throws IOException {
        assertThat(OnChainClient.parseChains("[{\"name\":\"Vazia\",\"tvl\":0},{\"name\":\"Ok\",\"tvl\":5,\"tokenSymbol\":null}]")).extracting(OnChainPort.ChainTvl::name).containsExactly("Ok");
        assertThatThrownBy(() -> OnChainClient.parseChains("{}")).isInstanceOf(IOException.class);
        assertThatThrownBy(() -> OnChainClient.parseStablecoins("{}")).isInstanceOf(IOException.class);
        assertThat(OnChainClient.parseStablecoins("{\"peggedAssets\":[]}")).isNull();
    }

    @Test void aFailingSourceYieldsEmptyNotAnException() {
        OnChainClient c = new OnChainClient((url, h) -> { throw new IOException("fora"); });
        assertThat(c.stablecoins()).isEmpty();
        assertThat(c.chains()).isEmpty();
    }
}
