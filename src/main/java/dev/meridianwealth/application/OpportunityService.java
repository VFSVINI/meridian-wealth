package dev.meridianwealth.application;

import dev.meridianwealth.domain.Assessment;
import dev.meridianwealth.domain.Instrument;
import dev.meridianwealth.domain.opportunity.OpportunityRadar;
import dev.meridianwealth.domain.opportunity.OpportunityRadar.Horizon;
import dev.meridianwealth.domain.opportunity.OpportunityRadar.Reading;
import dev.meridianwealth.domain.suitability.InvestorProfile;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Radar de janelas sobre os ativos que o motor consegue avaliar agora: quem não tem dado suficiente simplesmente não entra (nada é estimado). */
public class OpportunityService {
    public record Entry(Instrument instrument, Reading reading) {}

    private final MarketService market;

    public OpportunityService(MarketService market) { this.market = market; }

    /** Leitura de cada ativo avaliável para o perfil e o horizonte, da maior nota para a menor (fora do perfil ao final). */
    public List<Entry> radar(InvestorProfile profile, Horizon horizon) {
        List<Entry> out = new ArrayList<>();
        for (Instrument i : market.universe()) {
            if ("Índice".equals(i.assetClass())) continue;   // índice é referência, não dá para comprar: fora do radar
            Assessment a;
            try {
                a = market.assessment(i.symbol());
            } catch (RuntimeException e) {
                continue;   // sem barras suficientes para o motor: fora do radar, dito na tela pela contagem
            }
            out.add(new Entry(i, OpportunityRadar.read(a, profile, horizon)));
        }
        out.sort(Comparator.comparing((Entry e) -> e.reading().verdict() == OpportunityRadar.Verdict.OUT_OF_PROFILE).thenComparing(e -> -e.reading().score()).thenComparing(e -> e.instrument().symbol()));
        return out;
    }
}
