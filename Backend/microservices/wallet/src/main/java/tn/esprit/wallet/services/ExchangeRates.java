package tn.esprit.wallet.services;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tn.esprit.wallet.dto.ExchangeQuote;
import tn.esprit.wallet.exceptions.InvalidAmountException;
import tn.esprit.wallet.exceptions.InvalidWalletOperationException;

@Component
public class ExchangeRates {
    private final Map<String, BigDecimal> dinars;

    public ExchangeRates(@Value("${safepay.fx.usd-tnd:3.10}") BigDecimal usd,
                         @Value("${safepay.fx.eur-tnd:3.40}") BigDecimal eur) {
        if (usd.signum() <= 0 || eur.signum() <= 0) {
            throw new IllegalArgumentException("Les taux doivent être positifs.");
        }
        dinars = Map.of("TND", BigDecimal.ONE, "USD", usd, "EUR", eur);
    }

    public ExchangeQuote quote(String from, String to, BigDecimal amount) {
        if (from.equals(to) || !dinars.containsKey(from) || !dinars.containsKey(to)) {
            throw new InvalidWalletOperationException("Paire de devises indisponible.");
        }
        BigDecimal rate = dinars.get(from).divide(dinars.get(to), 10, RoundingMode.HALF_EVEN);
        BigDecimal received = amount.multiply(dinars.get(from)).divide(dinars.get(to), 2, RoundingMode.DOWN);
        if (received.signum() <= 0 || received.precision() > 19) {
            throw new InvalidAmountException("Montant à recevoir hors limites. Modifiez le montant.");
        }
        return new ExchangeQuote(to, rate, received);
    }
}
