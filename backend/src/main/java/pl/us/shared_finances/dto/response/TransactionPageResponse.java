package pl.us.shared_finances.dto.response;

import java.util.List;

// kształt jak TransactionPage na frontendzie; total = liczba wszystkich pasujących, nie tylko na stronie
public record TransactionPageResponse(
        List<TransactionResponse> items,
        long total
) {
}
