package tn.esprit.wallet.dto;

import java.math.BigDecimal;

/** Unités de devise cible pour une unité de la devise source. */
public record ExchangeQuote(String currency, BigDecimal rate, BigDecimal amount) {
    public boolean matches(ExchangeQuote other) {
        return other != null && currency.equals(other.currency)
                && other.rate != null && rate.compareTo(other.rate) == 0
                && other.amount != null && amount.compareTo(other.amount) == 0;
    }
}
