package tn.esprit.payment.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;

@Embeddable
public record Exchange(
        @NotNull @Pattern(regexp = "TND|USD|EUR")
        @Column(name = "target_currency", length = 3) String currency,
        @NotNull @Positive @Digits(integer = 8, fraction = 10)
        @Column(name = "exchange_rate", precision = 18, scale = 10) BigDecimal rate,
        @NotNull @Positive @Digits(integer = 17, fraction = 2)
        @Column(name = "target_amount", precision = 19, scale = 2) BigDecimal amount) {
    public boolean matches(Exchange other) {
        return other != null && currency.equals(other.currency)
                && rate.compareTo(other.rate) == 0 && amount.compareTo(other.amount) == 0;
    }
}
