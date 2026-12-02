package dev.meridianwealth.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Alinha os fechamentos de um benchmark às barras de um ativo pela data local de cada bolsa. Dia sem barra no benchmark (feriado de uma das bolsas) herda o último fechamento
 * anterior; datas anteriores à primeira barra do benchmark usam o primeiro fechamento disponível.
 */
public final class BenchmarkAlignment {
    private BenchmarkAlignment() {}

    /** @param bench barras do benchmark, não vazias; devolve um fechamento do benchmark para cada barra do ativo, na mesma ordem */
    public static double[] alignedCloses(List<Candle> asset, ZoneId assetZone, List<Candle> bench, ZoneId benchZone) {
        TreeMap<LocalDate, Double> byDay = new TreeMap<>();
        for (Candle c : bench) byDay.put(localDate(c.time(), benchZone), c.close());
        double first = bench.get(0).close();
        double[] out = new double[asset.size()];
        for (int i = 0; i < out.length; i++) {
            Map.Entry<LocalDate, Double> e = byDay.floorEntry(localDate(asset.get(i).time(), assetZone));
            out[i] = e == null ? first : e.getValue();
        }
        return out;
    }

    private static LocalDate localDate(long epochMillis, ZoneId zone) { return Instant.ofEpochMilli(epochMillis).atZone(zone).toLocalDate(); }
}
