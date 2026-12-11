package dev.meridianwealth.domain;

import java.util.Arrays;
import java.util.Optional;

/** Períodos do gráfico de preço. Os curtos usam barras dentro do dia; os longos usam barras semanais e mensais, para o gráfico caber na tela. {@code key} é o que a API e a tela trocam. */
public enum ChartRange {
    D1("1D", "1 dia", "5 min"),
    D3("3D", "3 dias", "30 min"),
    D5("5D", "5 dias", "30 min"),
    M1("1M", "1 mês", "1 dia"),
    M3("3M", "3 meses", "1 dia"),
    M6("6M", "6 meses", "1 dia"),
    Y1("1A", "1 ano", "1 dia"),
    Y5("5A", "5 anos", "1 semana"),
    MAX("MAX", "o máximo disponível", "1 mês");

    private final String key, label, barSize;

    ChartRange(String key, String label, String barSize) {
        this.key = key;
        this.label = label;
        this.barSize = barSize;
    }

    public String key() { return key; }

    public String label() { return label; }

    /** Duração de cada barra, para a tela dizer o que está desenhando. */
    public String barSize() { return barSize; }

    public boolean intraday() { return this == D1 || this == D3 || this == D5; }

    public static Optional<ChartRange> parse(String key) {
        if (key == null) return Optional.empty();
        String k = key.trim().toUpperCase(java.util.Locale.ROOT);
        return Arrays.stream(values()).filter(r -> r.key.equals(k)).findFirst();
    }
}
