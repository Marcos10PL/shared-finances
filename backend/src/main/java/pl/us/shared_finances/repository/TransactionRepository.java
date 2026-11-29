package pl.us.shared_finances.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import pl.us.shared_finances.entity.Transaction;
import pl.us.shared_finances.entity.User;
import pl.us.shared_finances.entity.enums.CategoryType;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

// lista z filtrami i paginacją idzie przez JpaSpecificationExecutor (patrz TransactionSpecifications)
public interface TransactionRepository extends JpaRepository<Transaction, Long>, JpaSpecificationExecutor<Transaction> {

    // transakcja z innego portfela wygląda jak nieistniejąca
    Optional<Transaction> findByIdAndWalletId(Long id, Long walletId);

    boolean existsByCategoryId(Long categoryId);

    // wszyscy, którzy kiedykolwiek dodali transakcję w portfelu, także byli członkowie
    @Query("select distinct t.author from Transaction t where t.wallet.id = :walletId")
    List<User> findAuthorsByWalletId(@Param("walletId") Long walletId);

    // suma kwot danego typu w przedziale dat (obie granice włącznie)
    @Query("""
            select coalesce(sum(t.amount), 0) from Transaction t
            where t.wallet.id = :walletId and t.type = :type and t.date between :from and :to
            """)
    BigDecimal sumAmountBetween(@Param("walletId") Long walletId, @Param("type") CategoryType type,
                                @Param("from") LocalDate from, @Param("to") LocalDate to);

    // podsumowanie miesiąca: sumy per autor i typ (z nich liczą się też sumy całego portfela)
    @Query("""
            select t.author.id as authorId, t.type as type, sum(t.amount) as amount from Transaction t
            where t.wallet.id = :walletId and t.date between :from and :to
            group by t.author.id, t.type
            """)
    List<AuthorTypeSum> sumByAuthorAndType(@Param("walletId") Long walletId,
                                           @Param("from") LocalDate from, @Param("to") LocalDate to);

    // podsumowanie miesiąca: wydatki per kategoria, od największych
    @Query("""
            select t.category.id as categoryId, t.category.name as name, sum(t.amount) as amount from Transaction t
            where t.wallet.id = :walletId and t.type = :type and t.date between :from and :to
            group by t.category.id, t.category.name
            order by sum(t.amount) desc, t.category.id asc
            """)
    List<CategorySum> sumByCategory(@Param("walletId") Long walletId, @Param("type") CategoryType type,
                                    @Param("from") LocalDate from, @Param("to") LocalDate to);

    interface AuthorTypeSum {
        Long getAuthorId();

        CategoryType getType();

        BigDecimal getAmount();
    }

    interface CategorySum {
        Long getCategoryId();

        String getName();

        BigDecimal getAmount();
    }
}
