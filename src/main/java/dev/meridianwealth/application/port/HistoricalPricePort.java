package dev.meridianwealth.application.port;

import dev.meridianwealth.domain.stress.StressTest.Series;
import java.time.LocalDate;
import java.util.Optional;

/** Porta de saída: fechamentos diários reais de um ativo numa janela de datas (o passado não muda); vazio quando o ativo não tem série ou a fonte não respondeu (nada é estimado). */
public interface HistoricalPricePort {
    Optional<Series> closes(String symbol, LocalDate from, LocalDate to);

    /** Moeda em que o ativo é negociado ({@code BRL}, {@code USD}...), ou vazio quando o ativo não existe. */
    Optional<String> currency(String symbol);

    /** Nome de exibição do ativo, ou vazio quando o ativo não existe. */
    Optional<String> label(String symbol);
}
