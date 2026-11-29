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

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class SummaryIntegrationTest {

    private static final LocalDate NOW = LocalDate.now();
    private static final String THIS_MONTH = NOW.toString().substring(0, 7);
    private static final String LAST_MONTH_DAY = NOW.minusMonths(1).toString();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private CategoryRepository categoryRepository;

    private ApiHelper api;

    private TestUser anna;   // właściciel
    private TestUser bartek; // członek
    private TestUser celina; // gość, bez transakcji
    private Long walletId;
    private Long incomeCategoryId;

    @BeforeEach
    void setUp() throws Exception {
        api = new ApiHelper(mockMvc);
        anna = api.register("Anna");
        walletId = api.createWallet(anna, "Wspólny");
        bartek = api.addToWallet(anna, walletId, "Bartek", "MEMBER");
        celina = api.addToWallet(anna, walletId, "Celina", "GUEST");
        incomeCategoryId = saveDefault("Pensja", CategoryType.INCOME);
    }

    @Test
    void sumyIWkladCzlonkow() throws Exception {
        Long jedzenie = saveDefault("Jedzenie", CategoryType.EXPENSE);
        add(anna, "INCOME", "5000", incomeCategoryId, NOW.toString());
        add(anna, "EXPENSE", "1000", jedzenie, NOW.toString());
        add(bartek, "EXPENSE", "1500.50", jedzenie, NOW.toString());
        add(bartek, "INCOME", "200", incomeCategoryId, NOW.toString());
        add(anna, "EXPENSE", "999", jedzenie, LAST_MONTH_DAY); // inny miesiąc, nie liczy się

        summary(celina, THIS_MONTH)
                .andExpect(jsonPath("$.income").value(5200))
                .andExpect(jsonPath("$.expenses").value(2500.50))
                .andExpect(jsonPath("$.balance").value(2699.50))
                // od największych wydatków; gość bez transakcji z zerami na końcu
                .andExpect(jsonPath("$.contributions[*].memberId",
                        contains(bartek.id().intValue(), anna.id().intValue(), celina.id().intValue())))
                .andExpect(jsonPath("$.contributions[0].income").value(200))
                .andExpect(jsonPath("$.contributions[0].expenses").value(1500.50))
                .andExpect(jsonPath("$.contributions[1].income").value(5000))
                .andExpect(jsonPath("$.contributions[2].expenses").value(0));
    }

    @Test
    void kategorie_top6IPozostale() throws Exception {
        // 8 kategorii wydatków po 10, 20, ... 80 zł; przychód nie wchodzi do zestawienia
        Long[] ids = new Long[8];
        for (int i = 0; i < 8; i++) {
            ids[i] = saveDefault("K" + (i + 1), CategoryType.EXPENSE);
            add(anna, "EXPENSE", String.valueOf((i + 1) * 10), ids[i], NOW.toString());
        }
        add(anna, "INCOME", "1000", incomeCategoryId, NOW.toString());

        // suma wydatków 360; Pozostałe = K1 + K2 = 30
        summary(anna, THIS_MONTH)
                .andExpect(jsonPath("$.categories", hasSize(7)))
                .andExpect(jsonPath("$.categories[0].id").value(ids[7]))
                .andExpect(jsonPath("$.categories[0].amount").value(80))
                .andExpect(jsonPath("$.categories[0].percent").value(22.22))
                .andExpect(jsonPath("$.categories[5].amount").value(30))
                .andExpect(jsonPath("$.categories[6].id").value(nullValue()))
                .andExpect(jsonPath("$.categories[6].name").value("Pozostałe"))
                .andExpect(jsonPath("$.categories[6].amount").value(30))
                .andExpect(jsonPath("$.categories[6].percent").value(8.33));
    }

    @Test
    void kategorie_maks6BezPozostalych() throws Exception {
        Long jedzenie = saveDefault("Jedzenie", CategoryType.EXPENSE);
        Long paliwo = saveDefault("Paliwo", CategoryType.EXPENSE);
        add(anna, "EXPENSE", "75", jedzenie, NOW.toString());
        add(bartek, "EXPENSE", "25", jedzenie, NOW.toString());
        add(anna, "EXPENSE", "100", paliwo, NOW.toString());

        summary(anna, THIS_MONTH)
                .andExpect(jsonPath("$.categories", hasSize(2)))
                .andExpect(jsonPath("$.categories[*].amount", contains(100.0, 100.0)))
                .andExpect(jsonPath("$.categories[*].percent", contains(50.0, 50.0)))
                .andExpect(jsonPath("$.categories[*].name", not(hasItem("Pozostałe"))));
    }

    @Test
    void pustyMiesiac_zera() throws Exception {
        summary(anna, "2001-01")
                .andExpect(jsonPath("$.income").value(0))
                .andExpect(jsonPath("$.expenses").value(0))
                .andExpect(jsonPath("$.balance").value(0))
                .andExpect(jsonPath("$.contributions", hasSize(3)))
                .andExpect(jsonPath("$.categories", hasSize(0)));
    }

    @Test
    void bezMiesiaca_biezacy() throws Exception {
        add(anna, "INCOME", "100", incomeCategoryId, NOW.toString());

        mockMvc.perform(get(url()).header("Authorization", anna.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.income").value(100));
    }

    @Test
    void bylyCzlonekZTransakcjamiWchodziDoWkladu() throws Exception {
        TestUser dawid = api.addToWallet(anna, walletId, "Dawid", "MEMBER");
        add(dawid, "INCOME", "50", incomeCategoryId, NOW.toString());
        mockMvc.perform(post("/api/wallets/" + walletId + "/leave").header("Authorization", dawid.bearer()))
                .andExpect(status().is2xxSuccessful());

        summary(anna, THIS_MONTH)
                .andExpect(jsonPath("$.income").value(50))
                .andExpect(jsonPath("$.contributions[*].memberId", hasItem(dawid.id().intValue())));
    }

    @Test
    void spozaPortfela_404_zlyMiesiac_400() throws Exception {
        TestUser obcy = api.register("Obcy");
        mockMvc.perform(get(url()).header("Authorization", obcy.bearer()))
                .andExpect(status().isNotFound())
                .andExpect(status().reason("WALLET_NOT_FOUND"));

        mockMvc.perform(get(url() + "?month=listopad").header("Authorization", anna.bearer()))
                .andExpect(status().isBadRequest());
    }

    // pomocnicze

    private String url() {
        return "/api/wallets/" + walletId + "/summary";
    }

    private ResultActions summary(TestUser user, String month) throws Exception {
        return mockMvc.perform(get(url() + "?month=" + month).header("Authorization", user.bearer()))
                .andExpect(status().isOk());
    }

    private void add(TestUser user, String type, String amount, Long categoryId, String date) throws Exception {
        mockMvc.perform(post("/api/wallets/" + walletId + "/transactions")
                        .header("Authorization", user.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "name": "T", "type": "%s", "amount": %s, "categoryId": %d, "date": "%s" }
                                """.formatted(type, amount, categoryId, date)))
                .andExpect(status().isCreated());
    }

    // baza H2 jest wspólna dla klas testowych, stąd unikalne nazwy
    private Long saveDefault(String name, CategoryType type) {
        Category category = new Category();
        category.setName(name + " " + UUID.randomUUID().toString().substring(0, 8));
        category.setType(type);
        return categoryRepository.save(category).getId();
    }
}
