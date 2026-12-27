package app.ecoshop.backend.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import app.ecoshop.backend.config.DemoProperties;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class CatalogServiceTest {
    private final CatalogRepository repository = mock(CatalogRepository.class);
    private final CatalogService service = new CatalogService(repository, new DemoProperties("MX", "MXN"), "build-test-key");

    @Test
    void rejectsDisabledCountryAndInvalidPagination() {
        assertThatThrownBy(() -> service.filters("AR"))
                .isInstanceOfSatisfying(CatalogFailure.class, e -> assertThat(e.code()).isEqualTo("COUNTRY_NOT_ENABLED"));
        assertThatThrownBy(() -> service.list("MX", null, null, null, null, null, null, "name_asc", 0, 49))
                .isInstanceOf(CatalogFailure.class);
        assertThatThrownBy(() -> service.list("MX", null, null, null, null, null, null, "unsafe", 0, 24))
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
    void exportRequiresConfiguredMatchingKey() {
        var unconfigured = new CatalogService(repository, new DemoProperties("MX", "MXN"), "");
        assertThatThrownBy(() -> unconfigured.export("MX", "")).isInstanceOf(CatalogFailure.class);
        assertThatThrownBy(() -> service.export("MX", null)).isInstanceOf(CatalogFailure.class);
        assertThatThrownBy(() -> service.export("MX", "wrong")).isInstanceOf(CatalogFailure.class);
        verifyNoInteractions(repository);
    }

    @Test
    void exportReturnsPublicProductsWithValidKey() {
        var id = UUID.randomUUID();
        var product = new CatalogModels.Product(id, "test", "Producto", null, "ACTIVE", null, null,
                List.of(), List.of(), List.of(), "MX", "ROAD", true, null, List.of(), null, null);
        when(repository.search(new CatalogRepository.Search("MX", null, null, null, null, null, null,
                "name_asc", 0, 48))).thenReturn(new CatalogRepository.Results(List.of(id), 1));
        when(repository.product(id, "MX")).thenReturn(Optional.of(product));
        assertThat(service.export("MX", "build-test-key")).containsExactly(product);
    }

    @Test
    void missingProductReturnsContractError() {
        when(repository.productId("missing", "MX")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.detail("missing", "MX"))
                .isInstanceOfSatisfying(CatalogFailure.class, e -> assertThat(e.code()).isEqualTo("PRODUCT_NOT_FOUND"));
    }

    @Test
    void validatesImpactFilter() {
        assertThatThrownBy(() -> service.list("MX", null, null, null, null, "UNKNOWN", null, "name_asc", 0, 24))
                .isInstanceOf(CatalogFailure.class);
        verifyNoInteractions(repository);
    }

    @Test
    void rejectsMalformedFiltersAndEmptyCountry() {
        assertThatThrownBy(() -> service.list("MX", "../bad", null, null, null, null, null, "name_asc", 0, 24))
                .isInstanceOf(CatalogFailure.class);
        assertThatThrownBy(() -> service.list("MX", null, null, "mex", null, null, null, "name_asc", 0, 24))
                .isInstanceOf(CatalogFailure.class);
        assertThatThrownBy(() -> service.filters(""))
                .isInstanceOfSatisfying(CatalogFailure.class, e -> assertThat(e.code()).isEqualTo("COUNTRY_NOT_ENABLED"));
        verifyNoInteractions(repository);
    }
}
