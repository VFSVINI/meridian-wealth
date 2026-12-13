package dev.meridianwealth.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.meridianwealth.application.port.FundsBrowsePort;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class FundsBrowseServiceTest {
    private final List<String> calls = new ArrayList<>();
    private FundsBrowseService service;

    @BeforeEach
    void setUp() {
        FundsBrowsePort port = (q, cls, inst, sort, offset, limit) -> {
            calls.add(q + "|" + cls + "|" + inst + "|" + sort + "|" + offset + "|" + limit);
            return new FundsBrowsePort.Page(120, List.of(new FundsBrowsePort.Row("00000000000191", "Fundo X", "Renda Fixa", "Renda Fixa Duração Baixa", "Público Geral", "Gestora", "Administradora")),
                    List.of(new FundsBrowsePort.Facet("Renda Fixa", 100)), List.of(new FundsBrowsePort.Facet("BTG", 60)));
        };
        service = new FundsBrowseService(port);
    }

    @Test void slicesByPageAndSizeAndCountsThePages() {
        FundsBrowseService.View v = service.browse("btg", "Renda Fixa", "Itaú", "", 2, 50);
        assertThat(calls).containsExactly("btg|Renda Fixa|Itaú||100|50");
        assertThat(v.total()).isEqualTo(120);
        assertThat(v.pages()).isEqualTo(3);
        assertThat(v.items()).hasSize(1);
        assertThat(v.classes()).hasSize(1);
        assertThat(v.institutions()).hasSize(1);
    }

    @Test void pageCountIsAtLeastOneWithNoResults() {
        FundsBrowseService s = new FundsBrowseService((q, c, i, so, o, l) -> new FundsBrowsePort.Page(0, List.of(), List.of(), List.of()));
        assertThat(s.browse("zzz", "", "", "", 0, 50).pages()).isEqualTo(1);
    }

    @Test void rejectsBadPagingAndTooLongFilters() {
        assertThatThrownBy(() -> service.browse("", "", "", "", -1, 50)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.browse("", "", "", "", 0, 9)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.browse("", "", "", "", 0, 101)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.browse("", "", "", "", Integer.MAX_VALUE, 100)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.browse("", "", "", "", FundsBrowseService.MAX_PAGE + 1, 50)).isInstanceOf(IllegalArgumentException.class);
        String big = "x".repeat(FundsBrowseService.MAX_QUERY + 1);
        assertThatThrownBy(() -> service.browse(big, "", "", "", 0, 50)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.browse("", big, "", "", 0, 50)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.browse("", "", big, "", 0, 50)).isInstanceOf(IllegalArgumentException.class);
        assertThat(service.browse("x".repeat(FundsBrowseService.MAX_QUERY), "", "", "", FundsBrowseService.MAX_PAGE, FundsBrowseService.MAX_SIZE).size()).isEqualTo(100);
    }

    @Test void passesTheSortAndRejectsUnknownOrders() {
        service.browse("", "", "", "ret12m", 0, 50);
        assertThat(calls).containsExactly("|||ret12m|0|50");
        assertThatThrownBy(() -> service.browse("", "", "", "nome; drop", 0, 50)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test void percentOfCdiNeedsBothNumbersAndAPositiveCdi() {
        var r = new FundsBrowsePort.Ret(new java.math.BigDecimal("12.0000"), new java.math.BigDecimal("14.0000"));
        assertThat(r.percentOfCdi()).isEqualByComparingTo("85.7");
        assertThat(new FundsBrowsePort.Ret(null, new java.math.BigDecimal("14")).percentOfCdi()).isNull();
        assertThat(new FundsBrowsePort.Ret(new java.math.BigDecimal("12"), null).percentOfCdi()).isNull();
        assertThat(new FundsBrowsePort.Ret(new java.math.BigDecimal("12"), java.math.BigDecimal.ZERO).percentOfCdi()).isNull();
    }
}
