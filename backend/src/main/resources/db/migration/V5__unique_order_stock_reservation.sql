-- Una reserva por SKU y pedido permite repetir las transiciones sin duplicar unidades.
CREATE UNIQUE INDEX uq_stock_reservations_order_sku ON stock_reservations (order_id, sku_id);
