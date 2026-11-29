package pl.us.shared_finances.dto.request;

import jakarta.validation.constraints.*;
import pl.us.shared_finances.entity.enums.CategoryType;

import java.math.BigDecimal;
import java.time.LocalDate;

// POST i PUT /api/wallets/{walletId}/transactions: autora nie podaje się, to zawsze zalogowany user
public record TransactionRequest(
        @NotBlank(message = "Nazwa transakcji jest wymagana")
        @Size(max = 100, message = "Nazwa może mieć maksymalnie 100 znaków")
        String name,

        @NotNull(message = "Typ transakcji jest wymagany")
        CategoryType type,

        @NotNull(message = "Kwota jest wymagana")
        @Positive(message = "Kwota musi być większa od zera")
        @Digits(integer = 10, fraction = 2, message = "Kwota może mieć maksymalnie 2 miejsca po przecinku")
        @DecimalMax(value = "9999999.99", message = "Maksymalna kwota to 9 999 999,99 zł")
        BigDecimal amount,

        @NotNull(message = "Kategoria jest wymagana")
        Long categoryId,

        @NotNull(message = "Data jest wymagana")
        @PastOrPresent(message = "Data nie może być z przyszłości")
        LocalDate date,

        @Size(max = 500, message = "Opis może mieć maksymalnie 500 znaków")
        String description
) {
}
