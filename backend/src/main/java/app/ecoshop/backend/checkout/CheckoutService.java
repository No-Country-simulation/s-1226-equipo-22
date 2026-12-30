package app.ecoshop.backend.checkout;

import app.ecoshop.backend.address.Address;
import app.ecoshop.backend.address.AddressRepository;
import app.ecoshop.backend.checkout.quote.QuoteFailure;
import app.ecoshop.backend.checkout.quote.QuoteModels;
import app.ecoshop.backend.checkout.quote.QuoteService;
import app.ecoshop.backend.error.ApiException;
import app.ecoshop.backend.error.ErrorCode;
import app.ecoshop.backend.identity.User;
import app.ecoshop.backend.identity.UserService;
import app.ecoshop.backend.payment.PaymentProperties;
import app.ecoshop.backend.payment.PaymentProvider;
import app.ecoshop.backend.payment.PaymentProviderException;
import app.ecoshop.backend.security.CurrentUser;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * Orquestación del checkout (ARCHITECTURE §3.5, §4.1, §10.3, §18.3).
 *
 * <p>Valida la sesión y la cotización, compara los importes confirmados antes de generar efectos y
 * coordina las dos transacciones más la llamada a Mercado Pago. Los reintentos con la misma
 * {@code Idempotency-Key} no crean pedidos ni reservas adicionales.
 */
@Service
public class CheckoutService {

    private static final Logger log = LoggerFactory.getLogger(CheckoutService.class);
    private static final String PROVIDER = "MERCADO_PAGO";
    private static final int MAX_LINES = 30;
    private static final int MAX_KEY_LENGTH = 255;

    private final QuoteService quoteService;
    private final CheckoutTransactionService transactions;
    private final CheckoutRepository repository;
    private final AddressRepository addresses;
    private final UserService userService;
    private final PaymentProvider provider;
    private final PaymentProperties paymentProperties;

    public CheckoutService(QuoteService quoteService, CheckoutTransactionService transactions,
            CheckoutRepository repository, AddressRepository addresses, UserService userService,
            PaymentProvider provider, PaymentProperties paymentProperties) {
        this.quoteService = quoteService;
        this.transactions = transactions;
        this.repository = repository;
        this.addresses = addresses;
        this.userService = userService;
        this.provider = provider;
        this.paymentProperties = paymentProperties;
    }

    public CheckoutModels.Response confirm(String idempotencyKey, CheckoutModels.Request body,
            CurrentUser currentUser) {
        requireValidShape(idempotencyKey, body);
        if (!paymentProperties.configured()) {
            throw new ApiException(ErrorCode.SERVICE_UNAVAILABLE, HttpStatus.SERVICE_UNAVAILABLE,
                    "El pago no está disponible con la configuración actual.");
        }
        User user = userService.ensureProfile(currentUser);
        String hash = hash(body);
        // La recuperación idempotente tiene prioridad (ARCHITECTURE §18.1, §18.3): un reintento con la
        // misma clave no vuelve a cotizar ni valida importes, de modo que reservar la última unidad o un
        // cambio de precio posterior no convierten un reintento legítimo en INSUFFICIENT_STOCK ni PRICE_CHANGED.
        var existing = repository.findIdempotency(user.id(), idempotencyKey);
        if (existing.isPresent()) {
            return resume(user, idempotencyKey, existing.get(), hash, currentUser);
        }
        QuoteModels.Response quote = requote(body, currentUser);
        if (!CheckoutAmounts.matches(confirmation(body), quote)) {
            throw priceChanged(quote);
        }
        CheckoutTransactionService.Started started;
        try {
            started = transactions.start(user.id(), idempotencyKey, hash, lines(body.country(), quote),
                    addressSnapshot(body.shippingAddressId()), body.country(), quote.currency(),
                    amount(quote.totals().items()), amount(quote.totals().shipping()),
                    amount(quote.totals().total()), amount(quote.impactSummary().footprintKgCo2e()),
                    amount(quote.impactSummary().avoidedVsBaselineKgCo2e()),
                    quote.impactSummary().factorSetVersion());
        } catch (DuplicateKeyException ex) {
            var row = repository.findIdempotency(user.id(), idempotencyKey)
                    .orElseThrow(CheckoutService::idempotencyReused);
            return resume(user, idempotencyKey, row, hash, currentUser);
        }
        return createPreference(user, idempotencyKey, started.orderId(), currentUser);
    }

    private CheckoutModels.Response resume(User user, String key, CheckoutRepository.Idempotency row,
            String hash, CurrentUser currentUser) {
        if (!row.requestHash().equals(hash)) {
            throw idempotencyReused();
        }
        var stored = repository.snapshotResponse(row.snapshot());
        if (stored.isPresent()) {
            return stored.get();
        }
        UUID orderId = repository.snapshotOrderId(row.snapshot()).orElseThrow(CheckoutService::idempotencyReused);
        String status = repository.orderStatus(orderId).orElseThrow(CheckoutService::invalid);
        if ("PENDING_PAYMENT".equals(status)) {
            if (repository.paymentExists(orderId)) {
                return repository.read(orderId).orElseThrow(CheckoutService::invalid);
            }
            return createPreference(user, key, orderId, currentUser);
        }
        if ("CANCELLED".equals(status)) {
            throw new ApiException(ErrorCode.PAYMENT_PROVIDER_ERROR, HttpStatus.BAD_GATEWAY,
                    "No se pudo iniciar el pago. Intente nuevamente.");
        }
        throw new ApiException(ErrorCode.INVALID_ORDER_STATE, HttpStatus.CONFLICT,
                "El pedido no admite un nuevo intento de pago.");
    }

    private CheckoutModels.Response createPreference(User user, String key, UUID orderId,
            CurrentUser currentUser) {
        var source = repository.preferenceSource(orderId).orElseThrow(CheckoutService::invalid);
        PaymentProvider.CheckoutResult result;
        try {
            result = provider.createCheckout(new PaymentProvider.CheckoutRequest(orderId.toString(),
                    source.country(), source.currency(), CheckoutPricing.money(source.total()),
                    currentUser.email(), source.items(), source.expiresAt()));
        } catch (PaymentProviderException ex) {
            if (ex.isDefinitive()) {
                // Rechazo definitivo del proveedor: se compensa el pedido (CANCELLED + liberar stock).
                log.error("Fallo definitivo al crear la preferencia del pedido {}", orderId, ex);
                transactions.compensate(orderId);
            } else {
                // Fallo ambiguo (timeout, conexión o 5xx): la preferencia pudo crearse, por lo que se
                // conserva el pedido PENDING_PAYMENT con su reserva; la repetición con la misma clave
                // reintenta la preferencia sin reservar stock otra vez (ARCHITECTURE §18.3.6).
                log.warn("Fallo ambiguo al crear la preferencia del pedido {}; se conserva para reintento", orderId, ex);
            }
            throw new ApiException(ErrorCode.PAYMENT_PROVIDER_ERROR, HttpStatus.BAD_GATEWAY,
                    "No se pudo iniciar el pago. Intente nuevamente.");
        }
        return transactions.complete(user.id(), key, orderId, source.total(), result.preferenceId(),
                result.redirectUrl());
    }

    private QuoteModels.Response requote(CheckoutModels.Request body, CurrentUser currentUser) {
        var lines = body.items().stream().map(line -> new QuoteModels.Line(line.skuId(), line.quantity())).toList();
        try {
            return quoteService.quote(
                    new QuoteModels.Request(body.country(), lines, body.shippingAddressId()), currentUser);
        } catch (QuoteFailure failure) {
            throw new ApiException(ErrorCode.valueOf(failure.code()), failure.status(), failure.getMessage());
        }
    }

    private List<CheckoutRepository.NewLine> lines(String country, QuoteModels.Response quote) {
        List<CheckoutRepository.NewLine> lines = new ArrayList<>();
        for (QuoteModels.Item item : quote.items()) {
            var sku = repository.sku(item.skuId(), country).orElseThrow(CheckoutService::invalid);
            lines.add(new CheckoutRepository.NewLine(item.skuId(), sku.productId(), sku.brandId(),
                    sku.name(), sku.skuAttributes(), item.quantity(), amount(item.unitPrice()),
                    amount(item.lineTotal()), sku.footprint(), sku.baseline(), sku.impactLevel()));
        }
        return lines;
    }

    private CheckoutModels.ShippingAddress addressSnapshot(UUID addressId) {
        Address address = addresses.findById(addressId).orElseThrow(() ->
                new ApiException(ErrorCode.ADDRESS_NOT_FOUND, HttpStatus.NOT_FOUND, "No se encontró la dirección."));
        return new CheckoutModels.ShippingAddress(address.recipientName(), address.line1(), address.line2(),
                address.city(), address.stateRegion(), address.postalCode(), address.phone());
    }

    private CheckoutAmounts.Confirmation confirmation(CheckoutModels.Request body) {
        var items = body.expectedItems().stream()
                .map(item -> new CheckoutAmounts.Item(item.skuId(), item.quantity(), item.unitPrice(),
                        item.lineTotal()))
                .toList();
        return new CheckoutAmounts.Confirmation(items, body.expectedShipping(),
                new CheckoutAmounts.Total(body.expectedTotal().amount(), body.expectedTotal().currency()));
    }

    private static ApiException priceChanged(QuoteModels.Response quote) {
        List<Map<String, Object>> details = new ArrayList<>();
        for (QuoteModels.Item item : quote.items()) {
            details.add(Map.of("sku_id", item.skuId(), "quantity", item.quantity(),
                    "unit_price", item.unitPrice(), "line_total", item.lineTotal(),
                    "available_quantity", item.availableQuantity()));
        }
        details.add(Map.of("shipping", quote.totals().shipping(), "total", quote.totals().total()));
        return new ApiException(ErrorCode.PRICE_CHANGED, HttpStatus.CONFLICT,
                "Los precios o el stock cambiaron. Revise el desglose vigente y confirme de nuevo.", details);
    }

    private static void requireValidShape(String key, CheckoutModels.Request body) {
        if (key == null || key.isBlank() || key.length() > MAX_KEY_LENGTH
                || body == null || body.country() == null || body.items() == null
                || body.items().isEmpty() || body.items().size() > MAX_LINES
                || body.shippingAddressId() == null || !PROVIDER.equals(body.paymentProvider())
                || body.expectedItems() == null || body.expectedShipping() == null
                || body.expectedTotal() == null || body.expectedTotal().amount() == null
                || body.expectedTotal().currency() == null) {
            throw invalid();
        }
        for (CheckoutModels.Line line : body.items()) {
            if (line == null || line.skuId() == null || line.quantity() == null
                    || line.quantity() < 1 || line.quantity() > 20) {
                throw invalid();
            }
        }
        for (CheckoutModels.ExpectedLine line : body.expectedItems()) {
            if (line == null || line.skuId() == null || line.quantity() == null) {
                throw invalid();
            }
        }
    }

    private static String hash(CheckoutModels.Request body) {
        StringBuilder canonical = new StringBuilder();
        canonical.append(body.country()).append('|').append(body.paymentProvider()).append('|')
                .append(body.shippingAddressId()).append('|');
        var items = new ArrayList<>(body.items());
        items.sort(Comparator.comparing(line -> line.skuId().toString()));
        for (CheckoutModels.Line line : items) {
            canonical.append(line.skuId()).append('=').append(line.quantity()).append(';');
        }
        canonical.append('|');
        var expected = new ArrayList<>(body.expectedItems());
        expected.sort(Comparator.comparing(line -> line.skuId().toString()));
        for (CheckoutModels.ExpectedLine line : expected) {
            canonical.append(line.skuId()).append('=').append(line.quantity()).append(':')
                    .append(line.unitPrice()).append(':').append(line.lineTotal()).append(';');
        }
        canonical.append('|').append(body.expectedShipping()).append('|')
                .append(body.expectedTotal().amount()).append(':').append(body.expectedTotal().currency());
        return sha256Hex(canonical.toString());
    }

    private static String sha256Hex(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 no disponible", ex);
        }
    }

    private BigDecimal amount(String value) {
        return value == null ? null : new BigDecimal(value);
    }

    private static ApiException invalid() {
        return new ApiException(ErrorCode.INVALID_REQUEST, HttpStatus.BAD_REQUEST,
                "La solicitud de checkout contiene datos inválidos.");
    }

    private static ApiException idempotencyReused() {
        return new ApiException(ErrorCode.IDEMPOTENCY_KEY_REUSED, HttpStatus.CONFLICT,
                "La Idempotency-Key ya se usó con un cuerpo distinto.");
    }
}
