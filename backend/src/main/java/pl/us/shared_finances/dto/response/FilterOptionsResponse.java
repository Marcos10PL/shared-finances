package pl.us.shared_finances.dto.response;

import java.util.List;

// GET /api/wallets/{walletId}/filters: wartości do filtrów listy i do formularza transakcji
public record FilterOptionsResponse(
        List<CategoryResponse> categories, // domyślne + własne kategorie właściciela portfela
        List<MemberResponse> members       // obecni członkowie + byli autorzy transakcji (role = null)
) {
}
