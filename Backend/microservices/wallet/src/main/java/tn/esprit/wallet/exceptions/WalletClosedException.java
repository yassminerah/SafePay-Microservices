package tn.esprit.wallet.exceptions;
public class WalletClosedException extends RuntimeException {
    public WalletClosedException(String message) { super(message); }
}
