package pl.us.shared_finances.service;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import pl.us.shared_finances.dto.request.TransactionRequest;
import pl.us.shared_finances.dto.response.*;
import pl.us.shared_finances.entity.*;
import pl.us.shared_finances.entity.enums.CategoryType;
import pl.us.shared_finances.entity.enums.WalletRole;
import pl.us.shared_finances.repository.CategoryRepository;
import pl.us.shared_finances.repository.MembershipRepository;
import pl.us.shared_finances.repository.TransactionRepository;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.*;

import static pl.us.shared_finances.repository.TransactionSpecifications.*;

@Service
@RequiredArgsConstructor
public class TransactionService {

    private static final LocalDate DATE_MIN = LocalDate.of(2000, 1, 1);
    public static final int DEFAULT_PAGE_SIZE = 12;
    private static final int MAX_PAGE_SIZE = 100;

    private final TransactionRepository transactionRepository;
    private final CategoryRepository categoryRepository;
    private final MembershipRepository membershipRepository;
    private final WalletPermissionService permissionService;

    // parametry listy; null / pusta lista = filtr wyłączony
    public record ListQuery(
            YearMonth month,
            CategoryType type,
            List<Long> categoryIds,
            List<Long> authorIds,
            String sort,
            int page, // od 1, jak na froncie
            int size
    ) {
    }

    // GET /api/wallets/{walletId}/transactions
    @Transactional(readOnly = true)
    public TransactionPageResponse getTransactions(Long walletId, Long userId, ListQuery query) {
        permissionService.requireMember(walletId, userId);

        if (query.page() < 1 || query.size() < 1 || query.size() > MAX_PAGE_SIZE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "INVALID_PAGE");
        }

        Specification<Transaction> where = Specification.allOf(
                inWallet(walletId),
                inMonth(query.month()),
                ofType(query.type()),
                inCategories(query.categoryIds()),
                byAuthors(query.authorIds())
        );
        PageRequest pageRequest = PageRequest.of(query.page() - 1, query.size(), toSort(query.sort()));

        Page<Transaction> page = transactionRepository.findAll(where, pageRequest);

        List<TransactionResponse> items = new ArrayList<>();
        for (Transaction transaction : page.getContent()) {
            items.add(toResponse(transaction));
        }
        return new TransactionPageResponse(items, page.getTotalElements());
    }

    // GET /api/wallets/{walletId}/filters
    @Transactional(readOnly = true)
    public FilterOptionsResponse getFilterOptions(Long walletId, Long userId) {
        permissionService.requireMember(walletId, userId);

        List<CategoryResponse> categories = new ArrayList<>();
        for (Category category : categoryRepository.findByUserIsNullOrUserIdOrderByNameAsc(requireOwnerId(walletId))) {
            categories.add(CategoryResponse.from(category));
        }

        List<MemberResponse> members = new ArrayList<>();
        Set<Long> memberIds = new HashSet<>();
        for (Membership membership : membershipRepository.findByWalletId(walletId)) {
            User user = membership.getUser();
            members.add(new MemberResponse(user.getId(), user.getDisplayName(), user.getEmail(), membership.getRole()));
            memberIds.add(user.getId());
        }

        // byli członkowie z transakcjami w portfelu, żeby dało się filtrować ich stare wpisy
        List<User> formerAuthors = new ArrayList<>();
        for (User author : transactionRepository.findAuthorsByWalletId(walletId)) {
            if (!memberIds.contains(author.getId())) {
                formerAuthors.add(author);
            }
        }
        formerAuthors.sort(Comparator.comparing(User::getDisplayName, String.CASE_INSENSITIVE_ORDER));
        for (User author : formerAuthors) {
            members.add(new MemberResponse(author.getId(), author.getDisplayName(), author.getEmail(), null));
        }

        return new FilterOptionsResponse(categories, members);
    }

    // POST /api/wallets/{walletId}/transactions
    @Transactional
    public TransactionResponse create(Long walletId, Long userId, TransactionRequest request) {
        Membership membership = permissionService.requireEditor(walletId, userId);

        Transaction transaction = new Transaction();
        transaction.setWallet(membership.getWallet());
        transaction.setAuthor(membership.getUser());
        apply(transaction, request, walletId);
        transactionRepository.save(transaction);

        return toResponse(transaction);
    }

    // PUT /api/wallets/{walletId}/transactions/{transactionId}
    @Transactional
    public TransactionResponse update(Long walletId, Long transactionId, Long userId, TransactionRequest request) {
        Transaction transaction = requireEditable(walletId, transactionId, userId);

        apply(transaction, request, walletId);
        transactionRepository.save(transaction);

        return toResponse(transaction);
    }

    // DELETE /api/wallets/{walletId}/transactions/{transactionId}
    @Transactional
    public void delete(Long walletId, Long transactionId, Long userId) {
        transactionRepository.delete(requireEditable(walletId, transactionId, userId));
    }

    // właściciel edytuje każdą transakcję, członek tylko swoje, gość żadnej
    private Transaction requireEditable(Long walletId, Long transactionId, Long userId) {
        Membership membership = permissionService.requireEditor(walletId, userId);

        Transaction transaction = transactionRepository.findByIdAndWalletId(transactionId, walletId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "TRANSACTION_NOT_FOUND"));

        if (membership.getRole() != WalletRole.OWNER && !transaction.getAuthor().getId().equals(userId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "NOT_AUTHOR");
        }
        return transaction;
    }

    private void apply(Transaction transaction, TransactionRequest request, Long walletId) {
        if (request.date().isBefore(DATE_MIN)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "INVALID_DATE");
        }

        Category category = requireWalletCategory(request.categoryId(), walletId);
        if (category.getType() != request.type()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "CATEGORY_TYPE_MISMATCH");
        }

        String description = request.description() == null ? null : request.description().trim();

        transaction.setName(request.name().trim());
        transaction.setType(request.type());
        transaction.setAmount(request.amount());
        transaction.setDate(request.date());
        transaction.setCategory(category);
        transaction.setDescription(description == null || description.isEmpty() ? null : description);
    }

    // w portfelu wolno użyć kategorii domyślnej albo własnej kategorii właściciela portfela,
    // dzięki temu wszyscy członkowie widzą ten sam zestaw (GET /filters)
    private Category requireWalletCategory(Long categoryId, Long walletId) {
        Category category = categoryRepository.findById(categoryId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "CATEGORY_NOT_FOUND"));

        if (category.getUser() != null && !category.getUser().getId().equals(requireOwnerId(walletId))) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "CATEGORY_NOT_FOUND");
        }
        return category;
    }

    private Long requireOwnerId(Long walletId) {
        return membershipRepository.findByWalletIdAndRole(walletId, WalletRole.OWNER)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "WALLET_NOT_FOUND"))
                .getUser().getId();
    }

    // id jako drugi klucz, żeby kolejność przy równych datach/kwotach była stała między stronami
    private static Sort toSort(String sort) {
        return switch (sort) {
            case "newest" -> Sort.by(Sort.Order.desc("date"), Sort.Order.desc("id"));
            case "oldest" -> Sort.by(Sort.Order.asc("date"), Sort.Order.asc("id"));
            case "amountDesc" -> Sort.by(Sort.Order.desc("amount"), Sort.Order.desc("id"));
            case "amountAsc" -> Sort.by(Sort.Order.asc("amount"), Sort.Order.asc("id"));
            default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "INVALID_SORT");
        };
    }

    private TransactionResponse toResponse(Transaction transaction) {
        return new TransactionResponse(
                transaction.getId(),
                transaction.getName(),
                transaction.getDescription(),
                transaction.getType(),
                transaction.getAmount(),
                transaction.getDate(),
                transaction.getCategory().getId(),
                transaction.getAuthor().getId(),
                transaction.getCreatedAt()
        );
    }
}
