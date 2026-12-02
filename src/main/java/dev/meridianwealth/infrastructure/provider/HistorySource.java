package dev.meridianwealth.infrastructure.provider;

import dev.meridianwealth.application.Quote;
import dev.meridianwealth.domain.Candle;
import java.util.ArrayList;
import java.util.List;

/**
 * Uma fonte de histórico de preços (estratégia). A ordem da lista em {@link #standard} é a ordem de tentativa: a primeira que responder com barras suficientes vence. Acrescentar uma
 * fonte é escrever uma classe e pô-la na lista; o {@link LiveMarketData} não muda.
 */
interface HistorySource {
    /** O que a fonte devolveu: barras e, quando ela traz, a última cotação (a Yahoo traz; as outras não). */
    record Fetched(List<Candle> candles, Quote lastQuote) {}

    /** Nome exibido como origem do dado. */
    String name();

    /** Se a fonte sabe atender este ativo (tem o símbolo dela e, quando exige, está habilitada). */
    boolean applies(Symbols sy);

    Fetched fetch(String symbol, Symbols sy);

    /** As fontes de histórico na ordem de tentativa: brapi (ações e FIIs do Brasil), Yahoo (quase tudo), Stooq (só habilitada) e Frankfurter (câmbio). */
    static List<HistorySource> standard(BrapiClient brapi, YahooClient yahoo, StooqClient stooq, FrankfurterClient frankfurter) {
        List<HistorySource> out = new ArrayList<>();
        out.add(new HistorySource() {
            @Override public String name() { return Provider.BRAPI.label(); }

            @Override public boolean applies(Symbols sy) { return sy.brapi() != null; }

            @Override public Fetched fetch(String symbol, Symbols sy) { return new Fetched(brapi.history(sy.brapi()), null); }
        });
        out.add(new HistorySource() {
            @Override public String name() { return "Yahoo"; }

            @Override public boolean applies(Symbols sy) { return sy.yahoo() != null; }

            @Override public Fetched fetch(String symbol, Symbols sy) {
                YahooClient.Chart c = yahoo.historyChart(sy.yahoo());
                return new Fetched(c.candles(), new Quote(symbol, c.price(), c.tsMillis(), "Yahoo"));
            }
        });
        out.add(new HistorySource() {
            @Override public String name() { return "Stooq"; }

            @Override public boolean applies(Symbols sy) { return sy.stooq() != null && stooq.enabled(); }

            @Override public Fetched fetch(String symbol, Symbols sy) { return new Fetched(stooq.history(sy.stooq()), null); }
        });
        out.add(new HistorySource() {
            @Override public String name() { return "Frankfurter"; }

            @Override public boolean applies(Symbols sy) { return sy.fxBase() != null; }

            @Override public Fetched fetch(String symbol, Symbols sy) { return new Fetched(frankfurter.history(sy.fxBase(), sy.fxQuote()), null); }
        });
        return List.copyOf(out);
    }
}
