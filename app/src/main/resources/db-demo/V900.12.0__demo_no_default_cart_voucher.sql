-- Demo carts must not start with a pre-applied voucher. Vouchers are only
-- applied when the shopper explicitly chooses one from the cart or checkout.
UPDATE carts
SET voucher_code = NULL
WHERE cart_id LIKE 'CART_DEMO_%'
  AND voucher_code IS NOT NULL;
