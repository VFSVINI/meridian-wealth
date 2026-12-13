package dev.meridianwealth.infrastructure.provider;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.function.Function;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Atualizador dos fundos (ADR 061): o robô do GitHub regera {@code funds.tsv} e {@code fund-returns.tsv} todo dia útil e os publica na branch {@code data} do repositório; este componente traz os dois
 * arquivos de lá no boot e a cada 6 horas, valida o conjunto e troca o retrato do {@link FundsBrowser} de uma vez. <b>Qualquer falha mantém o retrato anterior</b> (o do jar, no começo): fonte fora do ar,
 * arquivo cortado, linha inválida, poucos fundos ou data mais velha que a atual nunca derrubam a tela nem a deixam pela metade. Nenhum segredo e nenhum deploy.
 */
@Component
public class FundsRefresher {
    private static final Logger LOG = LoggerFactory.getLogger(FundsRefresher.class);
    /** Menos que isto é arquivo cortado ou vazio (o catálogo tem cerca de 11,8 mil classes, e cerca de 11 mil com cota). */
    static final int MIN_FUNDS = 10_000, MIN_WITH_QUOTES = 5_000;
    static final int MAX_BYTES = 8_000_000;
    static final String DEFAULT_URL = "https://raw.githubusercontent.com/VFSVINI/meridian-wealth/data/catalog/";

    private final FundsBrowser browser;
    private final boolean enabled;
    private final Function<String, String> fetcher;

    @Autowired
    public FundsRefresher(FundsBrowser browser, @Value("${meridianwealth.funds.refresh.enabled:true}") boolean enabled, @Value("${meridianwealth.funds.data-url:" + DEFAULT_URL + "}") String baseUrl) {
        this(browser, enabled, name -> download(baseUrl.endsWith("/") ? baseUrl + name : baseUrl + "/" + name));
    }

    FundsRefresher(FundsBrowser browser, boolean enabled, Function<String, String> fetcher) {
        this.browser = browser;
        this.enabled = enabled;
        this.fetcher = fetcher;
    }

    /** Exclusivo: duas rodadas ao mesmo tempo só gastariam rede e memória. */
    @Scheduled(fixedDelay = 6 * 3_600_000L, initialDelay = 30_000)
    public synchronized boolean refresh() {
        if (!enabled) return false;
        try {
            FundsBrowser.Snapshot next = FundsBrowser.parse(fetcher.apply("funds.tsv"), fetcher.apply("fund-returns.tsv"));
            String why = rejection(browser.snapshot(), next);
            if (why != null) {
                LOG.warn("Atualização dos fundos recusada, mantendo o retrato anterior: {}", why);
                return false;
            }
            browser.replace(next);
            LOG.info("Fundos atualizados: {} classes, dados até {}", next.funds().size(), next.asOf());
            return true;
        } catch (RuntimeException e) {
            LOG.warn("Atualização dos fundos falhou, mantendo o retrato anterior: {}", e.toString());
            return false;
        }
    }

    /** Motivo da recusa, ou nulo se o novo retrato pode entrar. */
    static String rejection(FundsBrowser.Snapshot now, FundsBrowser.Snapshot next) {
        if (next.funds().size() < MIN_FUNDS) return "só " + next.funds().size() + " fundos no cadastro";
        if (next.asOf() == null) return "retornos sem a data do informe";
        long withQuotes = next.funds().stream().filter(f -> f.perf() != null).count();
        if (withQuotes < MIN_WITH_QUOTES) return "só " + withQuotes + " fundos com cota";
        if (now.asOf() != null && next.asOf().isBefore(now.asOf())) return "data " + next.asOf() + " mais velha que a atual " + now.asOf();
        return null;
    }

    private static String download(String url) {
        HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).followRedirects(HttpClient.Redirect.NORMAL).build();
        HttpRequest req = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(30)).header("User-Agent", "MeridianWealth/0.2").GET().build();
        try {
            HttpResponse<InputStream> r = client.send(req, HttpResponse.BodyHandlers.ofInputStream());
            try (InputStream in = r.body()) {
                if (r.statusCode() != 200) throw new IllegalStateException("HTTP " + r.statusCode() + " em " + url);
                byte[] b = in.readNBytes(MAX_BYTES + 1);
                if (b.length > MAX_BYTES) throw new IllegalStateException("arquivo grande demais em " + url);
                return new String(b, StandardCharsets.UTF_8);
            }
        } catch (IOException e) {
            throw new IllegalStateException("falha ao baixar " + url, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("download interrompido", e);
        }
    }
}
