package pl.us.shared_finances.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.us.shared_finances.dto.response.MonthSummaryResponse;
import pl.us.shared_finances.dto.response.MonthSummaryResponse.CategoryShareResponse;
import pl.us.shared_finances.dto.response.MonthSummaryResponse.MemberContributionResponse;
import pl.us.shared_finances.entity.Membership;
import pl.us.shared_finances.entity.enums.CategoryType;
import pl.us.shared_finances.repository.MembershipRepository;
import pl.us.shared_finances.repository.TransactionRepository;
import pl.us.shared_finances.repository.TransactionRepository.AuthorTypeSum;
import pl.us.shared_finances.repository.TransactionRepository.CategorySum;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.*;

@Service
@RequiredArgsConstructor
public class SummaryService {

    private static final int TOP_CATEGORIES = 6;
    private static final String REST_NAME = "Pozostałe";

    private final TransactionRepository transactionRepository;
    private final MembershipRepository membershipRepository;
    private final WalletPermissionService permissionService;

    // GET /api/wallets/{walletId}/summary?month=YYYY-MM (bez month = bieżący miesiąc)
    @Transactional(readOnly = true)
    public MonthSummaryResponse getMonthSummary(Long walletId, Long userId, YearMonth month) {
        permissionService.requireMember(walletId, userId);

        LocalDate from = month.atDay(1);
        LocalDate to = month.atEndOfMonth();

        List<MemberContributionResponse> contributions = getContributions(walletId, from, to);

        BigDecimal income = BigDecimal.ZERO;
        BigDecimal expenses = BigDecimal.ZERO;
        for (MemberContributionResponse contribution : contributions) {
            income = income.add(contribution.income());
            expenses = expenses.add(contribution.expenses());
        }

        return new MonthSummaryResponse(
                income,
                expenses,
                income.subtract(expenses),
                contributions,
                getCategoryShares(walletId, from, to, expenses)
        );
    }

    // obecni członkowie (także z zerami) + byli członkowie, którzy mają transakcje w tym miesiącu
    private List<MemberContributionResponse> getContributions(Long walletId, LocalDate from, LocalDate to) {
        Map<Long, BigDecimal[]> sums = new LinkedHashMap<>(); // authorId -> [przychody, wydatki]

        for (Membership membership : membershipRepository.findByWalletId(walletId)) {
            sums.put(membership.getUser().getId(), new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO});
        }
        for (AuthorTypeSum sum : transactionRepository.sumByAuthorAndType(walletId, from, to)) {
            BigDecimal[] memberSums = sums.computeIfAbsent(sum.getAuthorId(),
                    id -> new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO});
            int index = sum.getType() == CategoryType.INCOME ? 0 : 1;
            memberSums[index] = memberSums[index].add(sum.getAmount());
        }

        List<MemberContributionResponse> result = new ArrayList<>();
        for (Map.Entry<Long, BigDecimal[]> entry : sums.entrySet()) {
            result.add(new MemberContributionResponse(entry.getKey(), entry.getValue()[0], entry.getValue()[1]));
        }
        // jak na froncie: od największych wydatków
        result.sort(Comparator.comparing(MemberContributionResponse::expenses).reversed());
        return result;
    }

    // wydatki per kategoria: TOP_CATEGORIES największych, reszta zsumowana w "Pozostałe"
    private List<CategoryShareResponse> getCategoryShares(Long walletId, LocalDate from, LocalDate to,
                                                          BigDecimal totalExpenses) {
        List<CategorySum> sums = transactionRepository.sumByCategory(walletId, CategoryType.EXPENSE, from, to);

        List<CategoryShareResponse> result = new ArrayList<>();
        BigDecimal rest = BigDecimal.ZERO;

        for (int i = 0; i < sums.size(); i++) {
            CategorySum sum = sums.get(i);
            if (i < TOP_CATEGORIES) {
                result.add(new CategoryShareResponse(sum.getCategoryId(), sum.getName(), sum.getAmount(),
                        percent(sum.getAmount(), totalExpenses)));
            } else {
                rest = rest.add(sum.getAmount());
            }
        }

        if (sums.size() > TOP_CATEGORIES) {
            result.add(new CategoryShareResponse(null, REST_NAME, rest, percent(rest, totalExpenses)));
        }
        return result;
    }

    private static BigDecimal percent(BigDecimal amount, BigDecimal total) {
        if (total.signum() == 0) {
            return BigDecimal.ZERO;
        }
        return amount.multiply(BigDecimal.valueOf(100)).divide(total, 2, RoundingMode.HALF_UP);
    }
}
