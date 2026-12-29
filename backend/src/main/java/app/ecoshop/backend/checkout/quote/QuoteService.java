package app.ecoshop.backend.checkout.quote;

import app.ecoshop.backend.checkout.CheckoutPricing;
import app.ecoshop.backend.config.DemoProperties;
import app.ecoshop.backend.security.CurrentUser;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class QuoteService {
    private final QuoteRepository repository;
    private final DemoProperties demo;

    public QuoteService(QuoteRepository repository, DemoProperties demo) {
        this.repository = repository;
        this.demo = demo;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public QuoteModels.Response quote(QuoteModels.Request request, CurrentUser user) {
        if (request == null || request.country() == null || request.lines() == null
                || request.lines().isEmpty() || request.lines().size() > 30) {
            throw invalid();
        }
        if (!request.country().equals(demo.country())) {
            throw new QuoteFailure(HttpStatus.UNPROCESSABLE_ENTITY, "COUNTRY_NOT_ENABLED",
                    "El país no está habilitado para la demo.");
        }
        boolean pending = request.shippingAddressId() == null;
        if (!pending) {
            if (user == null) {
                throw new QuoteFailure(HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "Se requiere una sesión.");
            }
            var address = repository.address(request.shippingAddressId()).orElseThrow(() ->
                    new QuoteFailure(HttpStatus.NOT_FOUND, "ADDRESS_NOT_FOUND", "No se encontró la dirección."));
            if (!address.subject().equals(user.subject())) {
                throw new QuoteFailure(HttpStatus.FORBIDDEN, "FORBIDDEN", "La dirección no pertenece al cliente.");
            }
            if (!address.country().equals(request.country())) {
                throw new QuoteFailure(HttpStatus.UNPROCESSABLE_ENTITY, "ADDRESS_COUNTRY_MISMATCH",
                        "La dirección pertenece a otro país.");
            }
        }

        var items = new ArrayList<QuoteModels.Item>();
        var seen = new HashSet<UUID>();
        Map<UUID, BigDecimal> brandTotals = new HashMap<>();
        Map<UUID, QuoteModels.Sku> brands = new HashMap<>();
        var versions = new HashSet<String>();
        BigDecimal subtotal = BigDecimal.ZERO;
        BigDecimal footprint = BigDecimal.ZERO;
        BigDecimal avoided = BigDecimal.ZERO;
        boolean completeImpact = true;
        boolean completeBaseline = true;
        for (var line : request.lines()) {
            if (line == null || line.skuId() == null || line.quantity() == null
                    || line.quantity() < 1 || line.quantity() > 20 || !seen.add(line.skuId())) {
                throw invalid();
            }
            var sku = repository.sku(line.skuId(), request.country()).orElseThrow(QuoteService::invalid);
            if (!sku.active() || !"ACTIVE".equals(sku.productStatus()) || sku.price() == null
                    || sku.shipping() == null || !demo.currency().equals(sku.currency())) {
                throw invalid();
            }
            if (sku.available() < line.quantity()) {
                throw new QuoteFailure(HttpStatus.CONFLICT, "INSUFFICIENT_STOCK", "Stock insuficiente.");
            }
            var quantity = BigDecimal.valueOf(line.quantity());
            var total = CheckoutPricing.lineTotal(sku.price(), line.quantity());
            subtotal = subtotal.add(total);
            brandTotals.merge(sku.brandId(), total, BigDecimal::add);
            brands.put(sku.brandId(), sku);
            items.add(new QuoteModels.Item(sku.id(), line.quantity(), CheckoutPricing.money(sku.price()),
                    CheckoutPricing.money(total), sku.available()));
            if (sku.footprint() == null || sku.factorSetVersion() == null) {
                completeImpact = false;
            } else {
                versions.add(sku.factorSetVersion());
                footprint = footprint.add(sku.footprint().multiply(quantity));
            }
            if (sku.baseline() == null) {
                completeBaseline = false;
            } else if (sku.footprint() != null) {
                avoided = avoided.add(sku.baseline().subtract(sku.footprint()).multiply(quantity));
            }
        }
        BigDecimal shipping = BigDecimal.ZERO;
        if (!pending) {
            for (var entry : brandTotals.entrySet()) {
                var sku = brands.get(entry.getKey());
                shipping = shipping.add(CheckoutPricing.brandShipping(entry.getValue(), sku.shipping(), sku.freeOver()));
            }
        }
        var impact = new QuoteModels.ImpactSummary(
                completeImpact ? impact(footprint) : null,
                completeImpact && completeBaseline ? impact(avoided) : null,
                "Estimado frente a un producto de referencia de la categoría",
                completeImpact && versions.size() == 1 ? versions.iterator().next() : null);
        return new QuoteModels.Response(request.country(), demo.currency(), items,
                new QuoteModels.Totals(CheckoutPricing.money(subtotal), pending ? null : CheckoutPricing.money(shipping),
                        pending ? null : CheckoutPricing.money(subtotal.add(shipping))), impact, pending);
    }

    private static String impact(BigDecimal value) {
        return value.setScale(3, RoundingMode.HALF_UP).setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private static QuoteFailure invalid() {
        return new QuoteFailure(HttpStatus.BAD_REQUEST, "INVALID_REQUEST",
                "La cotización contiene datos inválidos o productos no disponibles.");
    }
}
