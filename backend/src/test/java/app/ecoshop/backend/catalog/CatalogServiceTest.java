package app.ecoshop.backend.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

import app.ecoshop.backend.config.DemoProperties;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class CatalogServiceTest {
    private final CatalogRepository repository = mock(CatalogRepository.class);
    private final CatalogService service = new CatalogService(repository, new DemoProperties("MX", "MXN"),
            verifier("test-build-key"));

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

    @Test
    void exportRejectsMissingOrWrongKeyBeforeReadingTheCatalog() {
        assertThatThrownBy(() -> service.export("MX", null))
                .isInstanceOfSatisfying(CatalogFailure.class, failure -> {
                    assertThat(failure.status()).isEqualTo(HttpStatus.UNAUTHORIZED);
                    assertThat(failure.code()).isEqualTo("UNAUTHORIZED");
                    assertThat(failure.getMessage()).doesNotContain("test-build-key");
                });
        assertThatThrownBy(() -> service.export("MX", "wrong-key"))
                .isInstanceOfSatisfying(CatalogFailure.class, failure ->
                        assertThat(failure.getMessage()).isEqualTo("No autorizado."));
        verifyNoInteractions(repository);
    }

    @Test
    void exportReturnsVisibleProductsBrandsAndCategories() {
        var id = UUID.randomUUID();
        var product = new CatalogModels.Product(id, "botella", "Botella", null, "ACTIVE", null, null,
                List.of(), List.of(), List.of(), null, null, false, null, List.of(), null, null);
        var brand = new CatalogModels.BrandProfile(UUID.randomUUID(), "agua-viva", "Agua Viva", null, "Marca");
        var category = new CatalogModels.Category(UUID.randomUUID(), "botellas", "Botellas");
        when(repository.exportProductIds("MX")).thenReturn(List.of(id));
        when(repository.product(id, "MX")).thenReturn(Optional.of(product));
        when(repository.exportBrands("MX")).thenReturn(List.of(brand));
        when(repository.filters("MX")).thenReturn(new CatalogModels.Filters(
                List.of(category), List.of(), List.of(), List.of(), List.of()));

        var export = service.export(null, "test-build-key");

        assertThat(export.country()).isEqualTo("MX");
        assertThat(export.products()).containsExactly(product);
        assertThat(export.brands()).containsExactly(brand);
        assertThat(export.categories()).containsExactly(category);
    }

    @Test
    void unconfiguredBuildKeyRejectsEveryPresentedValue() {
        var closed = new CatalogService(repository, new DemoProperties("MX", "MXN"), verifier(""));
        assertThatThrownBy(() -> closed.export("MX", "test-build-key"))
                .isInstanceOfSatisfying(CatalogFailure.class, failure -> {
                    assertThat(failure.status()).isEqualTo(HttpStatus.UNAUTHORIZED);
                    assertThat(failure.code()).isEqualTo("UNAUTHORIZED");
                });
        assertThatThrownBy(() -> closed.export("MX", null)).isInstanceOf(CatalogFailure.class);
        verifyNoInteractions(repository);
    }

    private static BuildKeyVerifier verifier(String key) {
        var properties = new CatalogProperties();
        properties.setBuildKey(key);
        return new BuildKeyVerifier(properties);
    }
}
