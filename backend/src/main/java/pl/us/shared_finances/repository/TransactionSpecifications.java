package pl.us.shared_finances.repository;

import org.springframework.data.jpa.domain.Specification;
import pl.us.shared_finances.entity.Transaction;
import pl.us.shared_finances.entity.enums.CategoryType;

import java.time.YearMonth;
import java.util.List;

// warunki WHERE dla listy transakcji; pusty filtr = brak ograniczenia (conjunction to "1 = 1")
public final class TransactionSpecifications {

    private TransactionSpecifications() {
    }

    public static Specification<Transaction> inWallet(Long walletId) {
        return (root, query, cb) -> cb.equal(root.get("wallet").get("id"), walletId);
    }

    public static Specification<Transaction> inMonth(YearMonth month) {
        return (root, query, cb) -> month == null ? cb.conjunction()
                : cb.between(root.get("date"), month.atDay(1), month.atEndOfMonth());
    }

    public static Specification<Transaction> ofType(CategoryType type) {
        return (root, query, cb) -> type == null ? cb.conjunction() : cb.equal(root.get("type"), type);
    }

    public static Specification<Transaction> inCategories(List<Long> categoryIds) {
        return (root, query, cb) -> categoryIds == null || categoryIds.isEmpty() ? cb.conjunction()
                : root.get("category").get("id").in(categoryIds);
    }

    public static Specification<Transaction> byAuthors(List<Long> authorIds) {
        return (root, query, cb) -> authorIds == null || authorIds.isEmpty() ? cb.conjunction()
                : root.get("author").get("id").in(authorIds);
    }
}
