package dev.meridianwealth.web;

import dev.meridianwealth.application.portfolio.IncomeService;
import dev.meridianwealth.application.auth.AuthPrincipal;
import dev.meridianwealth.domain.MoneyBounds;
import java.math.BigDecimal;
import java.util.Locale;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * Proventos a receber (ADR 061). {@code /api/me/income} usa a carteira do usuário logado; {@code /api/income/{symbol}} simula uma quantidade de qualquer ativo do
 * universo, sem login. Só dado real do histórico de pagamentos; sem dado, o ativo vem com o motivo e fora dos totais.
 */
@RestController
@RequestMapping("/api")
public class IncomeController {
    private final IncomeService income;

    public IncomeController(IncomeService income) { this.income = income; }

    @GetMapping("/me/income")
    public IncomeService.Overview mine(@RequestAttribute(AuthPrincipal.REQUEST_ATTRIBUTE) AuthPrincipal who) { return income.overview(who); }

    @GetMapping("/income/{symbol}")
    public IncomeService.Row simulate(@PathVariable String symbol, @RequestParam BigDecimal quantity, @RequestParam(required = false) BigDecimal fx) {
        BigDecimal q;
        try {
            q = MoneyBounds.requirePositive(quantity, "quantidade", 8);
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
        BigDecimal rate = fx != null && fx.signum() > 0 && fx.compareTo(BigDecimal.valueOf(1000)) < 0 ? fx : null;
        return income.simulate(symbol.trim().toUpperCase(Locale.ROOT), q, rate).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Ativo fora do universo: " + symbol));
    }
}
