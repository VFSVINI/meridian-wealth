package dev.meridianwealth.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.meridianwealth.application.MarketServiceTest.InMemoryMarketData;
import dev.meridianwealth.application.port.CatalogBrowsePort;
import dev.meridianwealth.application.port.SignalStore;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class CatalogBrowseServiceTest {
    private final List<String> calls = new ArrayList<>();
    private CatalogBrowseService service;

    @BeforeEach
    void setUp() {
        SignalStore store = new SignalStore() {
            @Override public void save(SignalRecord record) { }

            @Override public List<SignalRecord> recent(String symbol, int limit) { return List.of(); }
        };
        MarketService market = new MarketService(new InMemoryMarketData(), store, new MarketServiceTest.CountingCache(), symbol -> Optional.empty(), new BacktestService());
        CatalogBrowsePort port = (q, cls, ex, offset, limit) -> {
            calls.add(q + "|" + cls + "|" + ex + "|" + offset + "|" + limit);
            List<CatalogBrowsePort.Row> items = List.of(new CatalogBrowsePort.Row("AAPL", "Apple", "Ação", "NYSE", "tecnologia", "Ação"), new CatalogBrowsePort.Row("NOVO1", "Novo", "Ação", "B3", "x", "Ação"));
            return new CatalogBrowsePort.Page(120, items, List.of(new CatalogBrowsePort.Facet("Ação", 100)), List.of(new CatalogBrowsePort.Facet("B3", 60)));
        };
        service = new CatalogBrowseService(port, market);
    }

    @Test void slicesByPageAndSizeAndCountsThePages() {
        CatalogBrowseService.View v = service.browse("apple", "Ação", "NYSE", 2, 50);
        assertThat(calls).containsExactly("apple|Ação|NYSE|100|50");
        assertThat(v.total()).isEqualTo(120);
        assertThat(v.pages()).as("120 ativos em páginas de 50").isEqualTo(3);
        assertThat(v.page()).isEqualTo(2);
        assertThat(v.size()).isEqualTo(50);
        assertThat(v.classes()).hasSize(1);
        assertThat(v.exchanges()).hasSize(1);
    }

    @Test void marksWhichItemsTheSystemAlreadyTracks() {
        CatalogBrowseService.View v = service.browse("", "", "", 0, 10);
        assertThat(v.items()).extracting(i -> i.row().symbol()).containsExactly("AAPL", "NOVO1");
        assertThat(v.items().get(0).tracked()).as("AAPL está no universo de teste").isTrue();
        assertThat(v.items().get(1).tracked()).isFalse();
    }

    @Test void pageCountIsAtLeastOneEvenWithNoResults() {
        CatalogBrowsePort empty = (q, cls, ex, offset, limit) -> new CatalogBrowsePort.Page(0, List.of(), List.of(), List.of());
        CatalogBrowseService s = new CatalogBrowseService(empty, new MarketService(new InMemoryMarketData(), new SignalStore() {
            @Override public void save(SignalRecord record) { }

            @Override public List<SignalRecord> recent(String symbol, int limit) { return List.of(); }
        }, new MarketServiceTest.CountingCache(), symbol -> Optional.empty(), new BacktestService()));
        assertThat(s.browse("zzz", "", "", 0, 50).pages()).isEqualTo(1);
    }

    @Test void rejectsBadPagingAndTooLongQueries() {
        assertThatThrownBy(() -> service.browse("", "", "", -1, 50)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.browse("", "", "", 0, 9)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.browse("", "", "", Integer.MAX_VALUE, 100)).as("página enorme estouraria o deslocamento").isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.browse("", "", "", CatalogBrowseService.MAX_PAGE + 1, 50)).isInstanceOf(IllegalArgumentException.class);
        assertThat(service.browse("", "", "", CatalogBrowseService.MAX_PAGE, 100).page()).isEqualTo(100_000);
        assertThatThrownBy(() -> service.browse("", "", "", 0, 101)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.browse("x".repeat(CatalogBrowseService.MAX_QUERY + 1), "", "", 0, 50)).isInstanceOf(IllegalArgumentException.class);
        assertThat(service.browse("x".repeat(CatalogBrowseService.MAX_QUERY), "", "", 0, CatalogBrowseService.MIN_SIZE).size()).isEqualTo(10);
        assertThat(service.browse("", "", "", 0, CatalogBrowseService.MAX_SIZE).size()).isEqualTo(100);
    }
}
