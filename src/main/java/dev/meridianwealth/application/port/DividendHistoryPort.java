package dev.meridianwealth.application.port;

import dev.meridianwealth.domain.income.IncomeForecast.Payout;
import java.util.List;
import java.util.Optional;

/** Porta de saída do histórico real de proventos de um ativo (últimos anos, por cota, na moeda do ativo). Vazio = o ativo não tem fonte ou a fonte não respondeu; lista vazia = a fonte respondeu e não houve pagamento. */
public interface DividendHistoryPort {
    Optional<List<Payout>> history(String symbol);
}
