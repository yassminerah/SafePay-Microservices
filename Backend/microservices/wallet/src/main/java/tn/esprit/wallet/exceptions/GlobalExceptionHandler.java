package tn.esprit.wallet.exceptions;

import jakarta.servlet.http.HttpServletRequest;
import java.time.LocalDateTime;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import tn.esprit.wallet.dto.ErrorResponse;

@RestControllerAdvice
public class GlobalExceptionHandler {
    @ExceptionHandler(org.springframework.web.server.ResponseStatusException.class)
    ResponseEntity<ErrorResponse> status(org.springframework.web.server.ResponseStatusException e, HttpServletRequest request) {
        return error(HttpStatus.valueOf(e.getStatusCode().value()), e.getReason(), request);
    }
    @ExceptionHandler(org.springframework.dao.ConcurrencyFailureException.class)
    ResponseEntity<ErrorResponse> concurrent(Exception e, HttpServletRequest request) {
        return error(HttpStatus.CONFLICT, "Operation concurrente ; reessayez", request);
    }
    @ExceptionHandler(DataIntegrityViolationException.class)
    ResponseEntity<ErrorResponse> integrity(Exception e, HttpServletRequest request) {
        return error(HttpStatus.CONFLICT, "Conflit de donnees", request);
    }
    @ExceptionHandler({org.springframework.http.converter.HttpMessageNotReadableException.class,
            org.springframework.web.method.annotation.MethodArgumentTypeMismatchException.class})
    ResponseEntity<ErrorResponse> malformed(Exception e, HttpServletRequest request) {
        return error(HttpStatus.BAD_REQUEST, "Requete mal formee", request);
    }
    @ExceptionHandler(WalletNotFoundException.class)
    ResponseEntity<ErrorResponse> notFound(Exception e, HttpServletRequest request) { return error(HttpStatus.NOT_FOUND, e, request); }
    @ExceptionHandler(InsufficientBalanceException.class)
    ResponseEntity<ErrorResponse> insufficient(Exception e, HttpServletRequest request) { return error(HttpStatus.UNPROCESSABLE_ENTITY, e, request); }
    @ExceptionHandler({WalletBlockedException.class,
            WalletClosedException.class, CurrencyMismatchException.class,
            DuplicateOperationException.class, InvalidWalletOperationException.class})
    ResponseEntity<ErrorResponse> conflict(Exception e, HttpServletRequest request) { return error(HttpStatus.CONFLICT, e, request); }
    @ExceptionHandler({InvalidAmountException.class, MethodArgumentNotValidException.class,
            IllegalArgumentException.class})
    ResponseEntity<ErrorResponse> badRequest(Exception e, HttpServletRequest request) {
        String message = e instanceof MethodArgumentNotValidException validation
                ? validation.getBindingResult().getFieldErrors().stream().findFirst()
                    .map(field -> field.getField() + ": " + field.getDefaultMessage()).orElse("Invalid request")
                : e.getMessage();
        return error(HttpStatus.BAD_REQUEST, message, request);
    }
    private ResponseEntity<ErrorResponse> error(HttpStatus status, Exception e, HttpServletRequest request) {
        return error(status, e.getMessage(), request);
    }
    private ResponseEntity<ErrorResponse> error(HttpStatus status, String message, HttpServletRequest request) {
        return ResponseEntity.status(status).body(new ErrorResponse(LocalDateTime.now(), status.value(),
                status.getReasonPhrase(), message, request.getRequestURI()));
    }
}
