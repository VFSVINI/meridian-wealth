package dev.meridianwealth.domain;

import java.util.ArrayList;
import java.util.List;

/**
 * Descarta barras com defeito da fonte: o preço sai do patamar de uma vez (mais de {@link #MAX_MOVE} numa barra) e <b>volta</b> ao patamar anterior em poucas barras, como as três barras
 * do XPML11 com fechamento cerca de 100 vezes menor entre dois pregões a 110 (medido na Yahoo em 2026-12-03, inclusive no preço ajustado). Isso não é retorno, e deixado no
 * histórico vira -99% e +10.000% que distorcem volatilidade, queda máxima e a nota do motor.
 *
 * <p>Só descarta; nunca preenche nem interpola (ADR 004). Mudança de patamar que <b>não volta</b> (desdobramento ou grupamento sem ajuste) é mantida como veio: nesse caso a
 * série inteira é suspeita e quem consome decide (a validação do motor deixa o ativo de fora).
 */
public final class CandleGlitches {
    /** Variação numa só barra, a partir de um patamar bom, que torna a barra suspeita. */
    public static final double MAX_MOVE = 0.5;
    /** Quantas barras à frente se procura a volta ao patamar. */
    public static final int LOOKAHEAD = 10;

    private CandleGlitches() {}

    public record Cleaned(List<Candle> candles, int dropped) {}

    public static Cleaned clean(List<Candle> candles) {
        List<Candle> out = new ArrayList<>(candles.size());
        double lastGood = Double.NaN;
        int dropped = 0;
        for (int i = 0; i < candles.size(); i++) {
            Candle c = candles.get(i);
            if (Double.isNaN(lastGood) || !outside(c.close(), lastGood)) {
                out.add(c);
                lastGood = c.close();
                continue;
            }
            int back = returnsToLevel(candles, i, lastGood);
            if (back < 0) {
                out.add(c);   // mudança de patamar que não volta: mantém e passa a ser o novo patamar
                lastGood = c.close();
            } else {
                dropped++;    // esta barra faz parte de um trecho que volta ao patamar: descarta
            }
        }
        return new Cleaned(List.copyOf(out), dropped);
    }

    /** Índice (maior que {@code from}) da primeira barra de volta ao patamar dentro do alcance, ou -1. */
    private static int returnsToLevel(List<Candle> cs, int from, double level) {
        for (int j = from + 1; j < cs.size() && j <= from + LOOKAHEAD; j++) {
            if (!outside(cs.get(j).close(), level)) return j;
        }
        return -1;
    }

    private static boolean outside(double close, double level) {
        if (level <= 0 || close <= 0) return close != level;
        double move = close / level - 1;
        return move > MAX_MOVE || move < -MAX_MOVE;
    }
}
