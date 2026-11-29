package pl.us.shared_finances.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import pl.us.shared_finances.dto.request.TransactionRequest;
import pl.us.shared_finances.dto.response.FilterOptionsResponse;
import pl.us.shared_finances.dto.response.TransactionPageResponse;
import pl.us.shared_finances.dto.response.TransactionResponse;
import pl.us.shared_finances.entity.enums.CategoryType;
import pl.us.shared_finances.service.TransactionService;
import pl.us.shared_finances.service.TransactionService.ListQuery;

import java.time.YearMonth;
import java.util.List;

@RestController
@RequestMapping("/api/wallets/{walletId}")
@RequiredArgsConstructor
public class TransactionController {

    private final TransactionService transactionService;

    // np. ?month=2026-11&type=EXPENSE&categoryIds=1,4&authorIds=3&sort=newest&page=1&size=12
    @GetMapping("/transactions")
    public TransactionPageResponse getTransactions(@PathVariable Long walletId,
                                                   @AuthenticationPrincipal Long userId,
                                                   @RequestParam(required = false) YearMonth month,
                                                   @RequestParam(required = false) CategoryType type,
                                                   @RequestParam(required = false) List<Long> categoryIds,
                                                   @RequestParam(required = false) List<Long> authorIds,
                                                   @RequestParam(defaultValue = "newest") String sort,
                                                   @RequestParam(defaultValue = "1") int page,
                                                   @RequestParam(defaultValue = "" + TransactionService.DEFAULT_PAGE_SIZE) int size) {
        ListQuery query = new ListQuery(month, type, categoryIds, authorIds, sort, page, size);
        return transactionService.getTransactions(walletId, userId, query);
    }

    // kategorie i osoby do filtrów oraz kategorie do formularza transakcji
    @GetMapping("/filters")
    public FilterOptionsResponse getFilterOptions(@PathVariable Long walletId,
                                                  @AuthenticationPrincipal Long userId) {
        return transactionService.getFilterOptions(walletId, userId);
    }

    @PostMapping("/transactions")
    @ResponseStatus(HttpStatus.CREATED)
    public TransactionResponse createTransaction(@PathVariable Long walletId,
                                                 @AuthenticationPrincipal Long userId,
                                                 @Valid @RequestBody TransactionRequest request) {
        return transactionService.create(walletId, userId, request);
    }

    @PutMapping("/transactions/{transactionId}")
    public TransactionResponse updateTransaction(@PathVariable Long walletId,
                                                 @PathVariable Long transactionId,
                                                 @AuthenticationPrincipal Long userId,
                                                 @Valid @RequestBody TransactionRequest request) {
        return transactionService.update(walletId, transactionId, userId, request);
    }

    @DeleteMapping("/transactions/{transactionId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteTransaction(@PathVariable Long walletId,
                                  @PathVariable Long transactionId,
                                  @AuthenticationPrincipal Long userId) {
        transactionService.delete(walletId, transactionId, userId);
    }
}
