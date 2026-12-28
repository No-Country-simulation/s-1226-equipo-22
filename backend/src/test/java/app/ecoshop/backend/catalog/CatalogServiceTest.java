package app.ecoshop.backend.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

import app.ecoshop.backend.config.DemoProperties;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class CatalogServiceTest {
    private final CatalogRepository repository = mock(CatalogRepository.class);
    private final CatalogService service = new CatalogService(repository, new DemoProperties("MX", "MXN"));

    @Test
    void rejectsDisabledCountryAndInvalidFilters() {
        assertThatThrownBy(() -> service.filters("AR"))
                .isInstanceOfSatisfying(CatalogFailure.class, e -> assertThat(e.code()).isEqualTo("COUNTRY_NOT_ENABLED"));
        assertThatThrownBy(() -> service.list("MX", null, null, null, null, null, null, "name_asc", 0, 49))
                .isInstanceOf(CatalogFailure.class);
        assertThatThrownBy(() -> service.list("MX", null, null, null, null, "UNKNOWN", null, "name_asc", 0, 24))
                .isInstanceOf(CatalogFailure.class);
        assertThatThrownBy(() -> service.list("MX", "../bad", null, null, null, null, null, "name_asc", 0, 24))
                .isInstanceOf(CatalogFailure.class);
        verifyNoInteractions(repository);
    }

    @Test
    void rejectsTooManyOrDuplicateSkus() {
        var ids = java.util.stream.IntStream.range(0, 51).mapToObj(n -> UUID.randomUUID()).toList();
        assertThatThrownBy(() -> service.prices("MX", ids)).isInstanceOf(CatalogFailure.class);
        var id = UUID.randomUUID();
        assertThatThrownBy(() -> service.prices("MX", List.of(id, id))).isInstanceOf(CatalogFailure.class);
        verifyNoInteractions(repository);
    }

    @Test
    void missingProductReturnsContractError() {
        when(repository.productId("missing", "MX")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.detail("missing", "MX"))
                .isInstanceOfSatisfying(CatalogFailure.class, e -> assertThat(e.code()).isEqualTo("PRODUCT_NOT_FOUND"));
    }
}
