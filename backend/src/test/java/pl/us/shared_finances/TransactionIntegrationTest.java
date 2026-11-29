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
import pl.us.shared_finances.repository.TransactionRepository;

import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class TransactionIntegrationTest {

    private static final String TODAY = LocalDate.now().toString();
    private static final String LAST_MONTH = LocalDate.now().minusMonths(1).toString();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private CategoryRepository categoryRepository;

    @Autowired
    private TransactionRepository transactionRepository;

    private ApiHelper api;

    private TestUser anna;      // właściciel
    private TestUser bartek;    // członek
    private TestUser celina;    // gość
    private TestUser obcy;      // spoza portfela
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
        obcy = api.register("Obcy");

        expenseCategoryId = saveDefault(CategoryType.EXPENSE);
        incomeCategoryId = saveDefault(CategoryType.INCOME);
    }

    // dodawanie

    @Test
    void nowaTransakcja_201_autoremJestZalogowany() throws Exception {
        create(bartek, json("  Zakupy  ", "EXPENSE", "123.45", expenseCategoryId, TODAY, "  "))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Zakupy"))
                .andExpect(jsonPath("$.amount").value(123.45))
                .andExpect(jsonPath("$.authorId").value(bartek.id()))
                .andExpect(jsonPath("$.categoryId").value(expenseCategoryId))
                .andExpect(jsonPath("$.date").value(TODAY))
                .andExpect(jsonPath("$.description").doesNotExist());

        list(celina, "")
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].name").value("Zakupy"));
    }

    @Test
    void gosc_403() throws Exception {
        create(celina, json("Zakupy", "EXPENSE", "10", expenseCategoryId, TODAY, null))
                .andExpect(status().isForbidden())
                .andExpect(status().reason("GUEST_READ_ONLY"));
    }

    @Test
    void spozaPortfela_404() throws Exception {
        create(obcy, json("Zakupy", "EXPENSE", "10", expenseCategoryId, TODAY, null))
                .andExpect(status().isNotFound())
                .andExpect(status().reason("WALLET_NOT_FOUND"));

        mockMvc.perform(get(url()).header("Authorization", obcy.bearer()))
                .andExpect(status().isNotFound());
        mockMvc.perform(get(filtersUrl()).header("Authorization", obcy.bearer()))
                .andExpect(status().isNotFound());
    }

    @Test
    void typNiezgodnyZKategoria_400() throws Exception {
        create(anna, json("Pensja", "INCOME", "10", expenseCategoryId, TODAY, null))
                .andExpect(status().isBadRequest())
                .andExpect(status().reason("CATEGORY_TYPE_MISMATCH"));
    }

    @Test
    void niepoprawneDane_400() throws Exception {
        create(anna, json("", "EXPENSE", "10", expenseCategoryId, TODAY, null)).andExpect(status().isBadRequest());
        create(anna, json("x".repeat(101), "EXPENSE", "10", expenseCategoryId, TODAY, null)).andExpect(status().isBadRequest());
        create(anna, json("Zakupy", "EXPENSE", "0", expenseCategoryId, TODAY, null)).andExpect(status().isBadRequest());
        create(anna, json("Zakupy", "EXPENSE", "10.001", expenseCategoryId, TODAY, null)).andExpect(status().isBadRequest());
        create(anna, json("Zakupy", "EXPENSE", "10000000", expenseCategoryId, TODAY, null)).andExpect(status().isBadRequest());
        create(anna, json("Zakupy", "EXPENSE", "10", expenseCategoryId, LocalDate.now().plusDays(1).toString(), null))
                .andExpect(status().isBadRequest());
        create(anna, json("Zakupy", "EXPENSE", "10", expenseCategoryId, "1999-12-31", null))
                .andExpect(status().isBadRequest())
                .andExpect(status().reason("INVALID_DATE"));
        create(anna, json("Zakupy", "EXPENSE", "10", expenseCategoryId, TODAY, "x".repeat(501)))
                .andExpect(status().isBadRequest());
    }

    // kategorie portfela = domyślne + właściciela

    @Test
    void czlonekUzywaKategoriiWlasciciela_201() throws Exception {
        Long kategoriaAnny = createCategory(anna, "Anny " + UUID.randomUUID(), "EXPENSE");

        create(bartek, json("Prezent", "EXPENSE", "10", kategoriaAnny, TODAY, null))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.categoryId").value(kategoriaAnny));
    }

    @Test
    void czlonekNieUzywaSwojejKategoriiWCudzymPortfelu_404() throws Exception {
        Long kategoriaBartka = createCategory(bartek, "Bartka " + UUID.randomUUID(), "EXPENSE");

        create(bartek, json("Hobby", "EXPENSE", "10", kategoriaBartka, TODAY, null))
                .andExpect(status().isNotFound())
                .andExpect(status().reason("CATEGORY_NOT_FOUND"));
    }

    @Test
    void kategoriaSpozaPortfela_404() throws Exception {
        Long kategoriaObcego = createCategory(obcy, "Prywatna " + UUID.randomUUID(), "EXPENSE");

        create(anna, json("Zakupy", "EXPENSE", "10", kategoriaObcego, TODAY, null))
                .andExpect(status().isNotFound())
                .andExpect(status().reason("CATEGORY_NOT_FOUND"));
    }

    // edycja i usuwanie

    @Test
    void czlonekEdytujeSwoja_200() throws Exception {
        Long id = createAndGetId(bartek, "Zakupy");

        update(bartek, id, json("Pensja", "INCOME", "500", incomeCategoryId, TODAY, "premia"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Pensja"))
                .andExpect(jsonPath("$.type").value("INCOME"))
                .andExpect(jsonPath("$.description").value("premia"))
                .andExpect(jsonPath("$.authorId").value(bartek.id()));
    }

    @Test
    void czlonekNieEdytujeCudzej_403() throws Exception {
        Long id = createAndGetId(anna, "Czynsz");

        update(bartek, id, json("Moje", "EXPENSE", "1", expenseCategoryId, TODAY, null))
                .andExpect(status().isForbidden())
                .andExpect(status().reason("NOT_AUTHOR"));
        remove(bartek, id)
                .andExpect(status().isForbidden())
                .andExpect(status().reason("NOT_AUTHOR"));

        assertThat(transactionRepository.findById(id)).isPresent();
    }

    @Test
    void wlascicielEdytujeIUsuwaKazda() throws Exception {
        Long id = createAndGetId(bartek, "Zakupy");

        update(anna, id, json("Zakupy duże", "EXPENSE", "99", expenseCategoryId, TODAY, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.authorId").value(bartek.id()));

        remove(anna, id).andExpect(status().isNoContent());
        assertThat(transactionRepository.findById(id)).isEmpty();
    }

    @Test
    void goscNieUsuwa_403() throws Exception {
        Long id = createAndGetId(anna, "Czynsz");

        remove(celina, id)
                .andExpect(status().isForbidden())
                .andExpect(status().reason("GUEST_READ_ONLY"));
    }

    @Test
    void transakcjaZInnegoPortfela_404() throws Exception {
        Long id = createAndGetId(anna, "Czynsz");
        Long innyPortfel = api.createWallet(anna, "Inny");

        mockMvc.perform(delete("/api/wallets/" + innyPortfel + "/transactions/" + id)
                        .header("Authorization", anna.bearer()))
                .andExpect(status().isNotFound())
                .andExpect(status().reason("TRANSACTION_NOT_FOUND"));
    }

    // lista: filtry, sortowanie, paginacja

    @Test
    void filtrMiesiaca() throws Exception {
        createAndGetId(anna, "Teraz", "EXPENSE", "10", expenseCategoryId, TODAY);
        createAndGetId(anna, "Wcześniej", "EXPENSE", "10", expenseCategoryId, LAST_MONTH);

        list(anna, "month=" + TODAY.substring(0, 7))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].name").value("Teraz"));

        // bez miesiąca: wszystko
        list(anna, "").andExpect(jsonPath("$.total").value(2));
    }

    @Test
    void filtrTypuKategoriiIAutora() throws Exception {
        createAndGetId(anna, "Czynsz", "EXPENSE", "1000", expenseCategoryId, TODAY);
        createAndGetId(anna, "Pensja", "INCOME", "5000", incomeCategoryId, TODAY);
        createAndGetId(bartek, "Zakupy", "EXPENSE", "100", expenseCategoryId, TODAY);

        list(anna, "type=INCOME")
                .andExpect(jsonPath("$.items[*].name", contains("Pensja")));
        list(anna, "categoryIds=" + expenseCategoryId)
                .andExpect(jsonPath("$.items[*].name", containsInAnyOrder("Czynsz", "Zakupy")));
        list(anna, "authorIds=" + bartek.id())
                .andExpect(jsonPath("$.items[*].name", contains("Zakupy")));
        list(anna, "authorIds=" + anna.id() + "," + bartek.id() + "&type=EXPENSE")
                .andExpect(jsonPath("$.total").value(2));
    }

    @Test
    void sortowanie() throws Exception {
        createAndGetId(anna, "Stara mała", "EXPENSE", "1", expenseCategoryId, LAST_MONTH);
        createAndGetId(anna, "Nowa duża", "EXPENSE", "300", expenseCategoryId, TODAY);
        createAndGetId(anna, "Nowa średnia", "EXPENSE", "20", expenseCategoryId, TODAY);

        list(anna, "sort=newest")
                .andExpect(jsonPath("$.items[*].name", contains("Nowa średnia", "Nowa duża", "Stara mała")));
        list(anna, "sort=oldest")
                .andExpect(jsonPath("$.items[*].name", contains("Stara mała", "Nowa duża", "Nowa średnia")));
        list(anna, "sort=amountDesc")
                .andExpect(jsonPath("$.items[*].name", contains("Nowa duża", "Nowa średnia", "Stara mała")));
        list(anna, "sort=amountAsc")
                .andExpect(jsonPath("$.items[*].name", contains("Stara mała", "Nowa średnia", "Nowa duża")));
    }

    @Test
    void paginacja_totalLiczyWszystkie() throws Exception {
        for (int i = 1; i <= 5; i++) {
            createAndGetId(anna, "T" + i, "EXPENSE", String.valueOf(i), expenseCategoryId, TODAY);
        }

        list(anna, "sort=amountAsc&size=2&page=1")
                .andExpect(jsonPath("$.total").value(5))
                .andExpect(jsonPath("$.items[*].name", contains("T1", "T2")));
        list(anna, "sort=amountAsc&size=2&page=3")
                .andExpect(jsonPath("$.items[*].name", contains("T5")));
        list(anna, "sort=amountAsc&size=2&page=4")
                .andExpect(jsonPath("$.total").value(5))
                .andExpect(jsonPath("$.items", hasSize(0)));
    }

    @Test
    void domyslnieStronaMa12() throws Exception {
        for (int i = 1; i <= 13; i++) {
            createAndGetId(anna, "T" + i);
        }

        list(anna, "")
                .andExpect(jsonPath("$.total").value(13))
                .andExpect(jsonPath("$.items", hasSize(12)));
    }

    @Test
    void niepoprawneParametryListy_400() throws Exception {
        mockMvc.perform(get(url() + "?sort=losowo").header("Authorization", anna.bearer()))
                .andExpect(status().isBadRequest())
                .andExpect(status().reason("INVALID_SORT"));
        mockMvc.perform(get(url() + "?page=0").header("Authorization", anna.bearer()))
                .andExpect(status().isBadRequest())
                .andExpect(status().reason("INVALID_PAGE"));
        mockMvc.perform(get(url() + "?size=101").header("Authorization", anna.bearer()))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get(url() + "?month=listopad").header("Authorization", anna.bearer()))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get(url() + "?type=COS").header("Authorization", anna.bearer()))
                .andExpect(status().isBadRequest());
    }

    // GET /filters

    @Test
    void filtry_kategorieWlascicielaIDomyslne() throws Exception {
        String kategoriaAnny = "Anny " + UUID.randomUUID();
        String kategoriaBartka = "Bartka " + UUID.randomUUID();
        createCategory(anna, kategoriaAnny, "EXPENSE");
        createCategory(bartek, kategoriaBartka, "EXPENSE");

        // gość też widzi, to te same wartości co u właściciela
        filters(celina)
                .andExpect(jsonPath("$.categories[*].id", hasItem(expenseCategoryId.intValue())))
                .andExpect(jsonPath("$.categories[*].name", hasItem(kategoriaAnny)))
                .andExpect(jsonPath("$.categories[*].name", not(hasItem(kategoriaBartka))));
    }

    @Test
    void filtry_obecniCzlonkowieIByliAutorzy() throws Exception {
        TestUser dawid = api.addToWallet(anna, walletId, "Dawid", "MEMBER");
        createAndGetId(dawid, "Pizza");
        mockMvc.perform(post("/api/wallets/" + walletId + "/leave").header("Authorization", dawid.bearer()))
                .andExpect(status().is2xxSuccessful());

        filters(anna)
                .andExpect(jsonPath("$.members", hasSize(4)))
                .andExpect(jsonPath("$.members[?(@.id == %d)].role".formatted(anna.id()), contains("OWNER")))
                .andExpect(jsonPath("$.members[?(@.id == %d)].role".formatted(celina.id()), contains("GUEST")))
                .andExpect(jsonPath("$.members[?(@.id == %d)].role".formatted(dawid.id()), contains((Object) null)));

        // stare wpisy byłego członka nadal da się odfiltrować
        list(anna, "authorIds=" + dawid.id())
                .andExpect(jsonPath("$.items[*].name", contains("Pizza")));
    }

    // saldo i limit w portfelu

    @Test
    void saldoIWydatkiMiesiacaWPortfelu() throws Exception {
        createAndGetId(anna, "Pensja", "INCOME", "5000", incomeCategoryId, TODAY);
        createAndGetId(anna, "Czynsz", "EXPENSE", "1500.50", expenseCategoryId, TODAY);
        createAndGetId(bartek, "Zakupy", "EXPENSE", "200", expenseCategoryId, TODAY);
        createAndGetId(anna, "Stary wydatek", "EXPENSE", "300", expenseCategoryId, LAST_MONTH);

        // oba tylko z bieżącego miesiąca: saldo 5000 - 1500.50 - 200, wydatki 1500.50 + 200
        mockMvc.perform(get("/api/wallets/" + walletId).header("Authorization", celina.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.balance").value(3299.50))
                .andExpect(jsonPath("$.monthlyExpenses").value(1700.50));
    }

    @Test
    void pustyPortfel_zera() throws Exception {
        mockMvc.perform(get("/api/wallets/" + walletId).header("Authorization", anna.bearer()))
                .andExpect(jsonPath("$.balance").value(0))
                .andExpect(jsonPath("$.monthlyExpenses").value(0));
    }

    // powiązania

    @Test
    void usuniecieUzywanejKategorii_409() throws Exception {
        Long kategoria = createCategory(anna, "Używana " + UUID.randomUUID(), "EXPENSE");
        createAndGetId(bartek, "Zakupy", "EXPENSE", "10", kategoria, TODAY);

        mockMvc.perform(delete("/api/categories/" + kategoria).header("Authorization", anna.bearer()))
                .andExpect(status().isConflict())
                .andExpect(status().reason("CATEGORY_IN_USE"));
    }

    @Test
    void usunieciePortfelaUsuwaTransakcje() throws Exception {
        Long id = createAndGetId(anna, "Czynsz");

        mockMvc.perform(delete("/api/wallets/" + walletId).header("Authorization", anna.bearer()))
                .andExpect(status().isNoContent());

        assertThat(transactionRepository.findById(id)).isEmpty();
    }

    // pomocnicze

    private String url() {
        return "/api/wallets/" + walletId + "/transactions";
    }

    private String filtersUrl() {
        return "/api/wallets/" + walletId + "/filters";
    }

    private static String json(String name, String type, String amount, Long categoryId, String date, String description) {
        String desc = description == null ? "null" : "\"" + description + "\"";
        return """
                { "name": "%s", "type": "%s", "amount": %s, "categoryId": %d, "date": "%s", "description": %s }
                """.formatted(name, type, amount, categoryId, date, desc);
    }

    private ResultActions list(TestUser user, String params) throws Exception {
        return mockMvc.perform(get(url() + "?" + params).header("Authorization", user.bearer()))
                .andExpect(status().isOk());
    }

    private ResultActions filters(TestUser user) throws Exception {
        return mockMvc.perform(get(filtersUrl()).header("Authorization", user.bearer()))
                .andExpect(status().isOk());
    }

    private ResultActions create(TestUser user, String body) throws Exception {
        return mockMvc.perform(post(url())
                .header("Authorization", user.bearer())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private Long createAndGetId(TestUser user, String name) throws Exception {
        return createAndGetId(user, name, "EXPENSE", "10", expenseCategoryId, TODAY);
    }

    private Long createAndGetId(TestUser user, String name, String type, String amount, Long categoryId, String date)
            throws Exception {
        String body = json(name, type, amount, categoryId, date, null);
        return ApiHelper.readLong(ApiHelper.body(create(user, body).andExpect(status().isCreated()).andReturn()), "$.id");
    }

    private ResultActions update(TestUser user, Long id, String body) throws Exception {
        return mockMvc.perform(put(url() + "/" + id)
                .header("Authorization", user.bearer())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private ResultActions remove(TestUser user, Long id) throws Exception {
        return mockMvc.perform(delete(url() + "/" + id).header("Authorization", user.bearer()));
    }

    private Long createCategory(TestUser user, String name, String type) throws Exception {
        String json = ApiHelper.body(mockMvc.perform(post("/api/categories")
                        .header("Authorization", user.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "name": "%s", "type": "%s" }
                                """.formatted(name, type)))
                .andExpect(status().isCreated())
                .andReturn());
        return ApiHelper.readLong(json, "$.id");
    }

    // baza H2 jest wspólna dla klas testowych, stąd unikalne nazwy
    private Long saveDefault(CategoryType type) {
        Category category = new Category();
        category.setName("Domyślna " + UUID.randomUUID().toString().substring(0, 8));
        category.setType(type);
        return categoryRepository.save(category).getId();
    }
}
