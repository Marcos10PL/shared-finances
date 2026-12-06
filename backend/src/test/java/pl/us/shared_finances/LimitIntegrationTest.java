package pl.us.shared_finances;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import pl.us.shared_finances.ApiHelper.TestUser;
import pl.us.shared_finances.entity.Category;
import pl.us.shared_finances.entity.enums.CategoryType;
import pl.us.shared_finances.repository.CategoryRepository;

import java.time.LocalDate;
import java.util.UUID;

import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Limit miesięczny: ustawianie (tylko właściciel), walidacja i wykorzystanie (monthlyExpenses).
@SpringBootTest
@AutoConfigureMockMvc
class LimitIntegrationTest {

    private static final String TODAY = LocalDate.now().toString();
    private static final String LAST_MONTH = LocalDate.now().minusMonths(1).toString();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private CategoryRepository categoryRepository;

    private ApiHelper api;

    private TestUser anna;      // właściciel
    private TestUser bartek;    // członek
    private TestUser celina;    // gość
    private Long walletId;
    private Long expenseCategoryId;
    private Long incomeCategoryId;

    @BeforeEach
    void setUp() throws Exception {
        api = new ApiHelper(mockMvc);
        anna = api.register("Anna");
        walletId = api.createWallet(anna, "Wspólny");
        bartek = api.addToWallet(anna, walletId, "Bartek", "MEMBER");
        celina = api.addToWallet(anna, walletId, "Celina", "GUEST");

        expenseCategoryId = saveDefault(CategoryType.EXPENSE);
        incomeCategoryId = saveDefault(CategoryType.INCOME);
    }

    // ustawianie limitu

    @Test
    void nowyPortfel_bezLimitu() throws Exception {
        wallet(anna)
                .andExpect(jsonPath("$.monthlyLimit").value(nullValue()))
                .andExpect(jsonPath("$.warningThreshold").value(nullValue()));
    }

    @Test
    void wlascicielUstawiaLimitIProg_200_widocznyDlaWszystkich() throws Exception {
        setLimit(anna, "2500.50", 80)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.monthlyLimit").value(2500.50))
                .andExpect(jsonPath("$.warningThreshold").value(80));

        wallet(celina)
                .andExpect(jsonPath("$.monthlyLimit").value(2500.50))
                .andExpect(jsonPath("$.warningThreshold").value(80));
    }

    @Test
    void usuniecieLimitu_zerujeTezProg() throws Exception {
        setLimit(anna, "1000", 80).andExpect(status().isOk());

        setLimit(anna, null, 80)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.monthlyLimit").value(nullValue()))
                .andExpect(jsonPath("$.warningThreshold").value(nullValue()));

        wallet(anna)
                .andExpect(jsonPath("$.monthlyLimit").value(nullValue()))
                .andExpect(jsonPath("$.warningThreshold").value(nullValue()));
    }

    @Test
    void limitBezProgu_200() throws Exception {
        setLimit(anna, "1000", null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.monthlyLimit").value(1000.0))
                .andExpect(jsonPath("$.warningThreshold").value(nullValue()));
    }

    @Test
    void czlonekNieUstawiaLimitu_403_NOT_OWNER() throws Exception {
        setLimit(anna, "1000", 80).andExpect(status().isOk());

        setLimit(bartek, "99999", 50)
                .andExpect(status().isForbidden())
                .andExpect(status().reason("NOT_OWNER"));

        wallet(anna)
                .andExpect(jsonPath("$.monthlyLimit").value(1000.0))
                .andExpect(jsonPath("$.warningThreshold").value(80));
    }

    @Test
    void goscNieUstawiaLimitu_403() throws Exception {
        setLimit(celina, "1000", 80).andExpect(status().isForbidden());

        wallet(anna).andExpect(jsonPath("$.monthlyLimit").value(nullValue()));
    }

    @Test
    void niepoprawnyLimitLubProg_400() throws Exception {
        setLimit(anna, "0", 80).andExpect(status().isBadRequest());
        setLimit(anna, "-100", 80).andExpect(status().isBadRequest());
        setLimit(anna, "100.001", 80).andExpect(status().isBadRequest());
        setLimit(anna, "10000000", 80).andExpect(status().isBadRequest());
        setLimit(anna, "1000", 0).andExpect(status().isBadRequest());
        setLimit(anna, "1000", 101).andExpect(status().isBadRequest());

        wallet(anna).andExpect(jsonPath("$.monthlyLimit").value(nullValue()));
    }

    @Test
    void wartosciGraniczne_200() throws Exception {
        setLimit(anna, "9999999.99", 100)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.monthlyLimit").value(9999999.99))
                .andExpect(jsonPath("$.warningThreshold").value(100));

        setLimit(anna, "0.01", 1)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.monthlyLimit").value(0.01))
                .andExpect(jsonPath("$.warningThreshold").value(1));
    }

    // wykorzystanie limitu

    @Test
    void przekroczenieLimitu_nieBlokujeDodawaniaWydatkow() throws Exception {
        setLimit(anna, "100", 80).andExpect(status().isOk());

        addTransaction(bartek, "Zakupy", "EXPENSE", "90", expenseCategoryId, TODAY)
                .andExpect(status().isCreated());
        addTransaction(bartek, "Kino", "EXPENSE", "60", expenseCategoryId, TODAY)
                .andExpect(status().isCreated());

        wallet(anna)
                .andExpect(jsonPath("$.monthlyLimit").value(100.0))
                .andExpect(jsonPath("$.monthlyExpenses").value(150.0));
    }

    @Test
    void wykorzystanie_tylkoWydatkiBiezacegoMiesiacaWszystkichCzlonkow() throws Exception {
        setLimit(anna, "1000", 80).andExpect(status().isOk());

        addTransaction(anna, "Czynsz", "EXPENSE", "400.25", expenseCategoryId, TODAY).andExpect(status().isCreated());
        addTransaction(bartek, "Zakupy", "EXPENSE", "99.75", expenseCategoryId, TODAY).andExpect(status().isCreated());
        // nie wliczają się: przychód i wydatek z poprzedniego miesiąca
        addTransaction(anna, "Pensja", "INCOME", "5000", incomeCategoryId, TODAY).andExpect(status().isCreated());
        addTransaction(anna, "Stary", "EXPENSE", "700", expenseCategoryId, LAST_MONTH).andExpect(status().isCreated());

        wallet(celina).andExpect(jsonPath("$.monthlyExpenses").value(500.0));
    }

    @Test
    void wykorzystanie_aktualizujeSiePoEdycjiIUsunieciu() throws Exception {
        setLimit(anna, "1000", 80).andExpect(status().isOk());
        Long id = createAndGetId(bartek, "Zakupy", "EXPENSE", "300", expenseCategoryId, TODAY);

        wallet(anna).andExpect(jsonPath("$.monthlyExpenses").value(300.0));

        // przeniesienie do poprzedniego miesiąca zdejmuje kwotę z wykorzystania
        mockMvc.perform(put(transactionsUrl() + "/" + id)
                        .header("Authorization", bartek.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(transactionJson("Zakupy", "EXPENSE", "300", expenseCategoryId, LAST_MONTH)))
                .andExpect(status().isOk());
        wallet(anna).andExpect(jsonPath("$.monthlyExpenses").value(0));

        Long drugi = createAndGetId(bartek, "Kino", "EXPENSE", "50", expenseCategoryId, TODAY);
        wallet(anna).andExpect(jsonPath("$.monthlyExpenses").value(50.0));

        mockMvc.perform(delete(transactionsUrl() + "/" + drugi).header("Authorization", bartek.bearer()))
                .andExpect(status().isNoContent());
        wallet(anna).andExpect(jsonPath("$.monthlyExpenses").value(0));
    }

    @Test
    void wykorzystanieLiczoneTakzeBezLimitu() throws Exception {
        addTransaction(anna, "Czynsz", "EXPENSE", "120", expenseCategoryId, TODAY).andExpect(status().isCreated());

        wallet(anna)
                .andExpect(jsonPath("$.monthlyLimit").value(nullValue()))
                .andExpect(jsonPath("$.monthlyExpenses").value(120.0));
    }

    @Test
    void limitJestPerPortfel() throws Exception {
        Long innyPortfel = api.createWallet(anna, "Inny");
        setLimit(anna, "500", 50).andExpect(status().isOk());
        addTransaction(anna, "Czynsz", "EXPENSE", "200", expenseCategoryId, TODAY).andExpect(status().isCreated());

        mockMvc.perform(get("/api/wallets/" + innyPortfel).header("Authorization", anna.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.monthlyLimit").value(nullValue()))
                .andExpect(jsonPath("$.monthlyExpenses").value(0));
    }

    // pomocnicze

    private ResultActions wallet(TestUser user) throws Exception {
        return mockMvc.perform(get("/api/wallets/" + walletId).header("Authorization", user.bearer()))
                .andExpect(status().isOk());
    }

    private ResultActions setLimit(TestUser user, String limit, Integer threshold) throws Exception {
        return mockMvc.perform(put("/api/wallets/" + walletId)
                .header("Authorization", user.bearer())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        { "name": "Wspólny", "monthlyLimit": %s, "warningThreshold": %s }
                        """.formatted(limit, threshold)));
    }

    private String transactionsUrl() {
        return "/api/wallets/" + walletId + "/transactions";
    }

    private static String transactionJson(String name, String type, String amount, Long categoryId, String date) {
        return """
                { "name": "%s", "type": "%s", "amount": %s, "categoryId": %d, "date": "%s" }
                """.formatted(name, type, amount, categoryId, date);
    }

    private ResultActions addTransaction(TestUser user, String name, String type, String amount, Long categoryId,
                                         String date) throws Exception {
        return mockMvc.perform(post(transactionsUrl())
                .header("Authorization", user.bearer())
                .contentType(MediaType.APPLICATION_JSON)
                .content(transactionJson(name, type, amount, categoryId, date)));
    }

    private Long createAndGetId(TestUser user, String name, String type, String amount, Long categoryId, String date)
            throws Exception {
        return ApiHelper.readLong(ApiHelper.body(addTransaction(user, name, type, amount, categoryId, date)
                .andExpect(status().isCreated()).andReturn()), "$.id");
    }

    // baza H2 jest wspólna dla klas testowych, stąd unikalne nazwy
    private Long saveDefault(CategoryType type) {
        Category category = new Category();
        category.setName("Domyślna " + UUID.randomUUID().toString().substring(0, 8));
        category.setType(type);
        return categoryRepository.save(category).getId();
    }
}
