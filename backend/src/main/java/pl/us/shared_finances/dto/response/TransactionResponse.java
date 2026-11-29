package pl.us.shared_finances.dto.response;

import pl.us.shared_finances.entity.enums.CategoryType;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

public record TransactionResponse(
        Long id,
        String name,
        String description, // null = brak opisu
        CategoryType type,
        BigDecimal amount,
        LocalDate date,
        Long categoryId,
        Long authorId,
        LocalDateTime createdAt
) {
}
