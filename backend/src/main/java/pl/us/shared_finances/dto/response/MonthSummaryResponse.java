package pl.us.shared_finances.dto.response;

import java.math.BigDecimal;
import java.util.List;

// GET /api/wallets/{walletId}/summary; kształt jak MonthSummary na frontendzie
public record MonthSummaryResponse(
        BigDecimal income,
        BigDecimal expenses,
        BigDecimal balance, // income - expenses w tym miesiącu
        List<MemberContributionResponse> contributions, // od największych wydatków
        List<CategoryShareResponse> categories // top 6 wydatków + ewentualnie "Pozostałe"
) {
    public record MemberContributionResponse(
            Long memberId,
            BigDecimal income,
            BigDecimal expenses
    ) {
    }

    public record CategoryShareResponse(
            Long id, // null = "Pozostałe"
            String name,
            BigDecimal amount,
            BigDecimal percent // udział w wydatkach miesiąca, 0-100
    ) {
    }
}
