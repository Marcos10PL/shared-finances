package pl.us.shared_finances.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import pl.us.shared_finances.dto.response.MonthSummaryResponse;
import pl.us.shared_finances.service.SummaryService;

import java.time.YearMonth;

@RestController
@RequestMapping("/api/wallets/{walletId}/summary")
@RequiredArgsConstructor
public class SummaryController {

    private final SummaryService summaryService;

    // np. ?month=2026-11; bez month = bieżący miesiąc
    @GetMapping
    public MonthSummaryResponse getMonthSummary(@PathVariable Long walletId,
                                                @AuthenticationPrincipal Long userId,
                                                @RequestParam(required = false) YearMonth month) {
        return summaryService.getMonthSummary(walletId, userId, month == null ? YearMonth.now() : month);
    }
}
