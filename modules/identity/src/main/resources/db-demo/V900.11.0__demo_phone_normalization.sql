-- Some generated demo phones lost digits and break carrier validation. Pad only
-- the short +84 numbers up to the standard +84 + 9 digits; leave valid rows alone.
UPDATE users
SET phone = rpad(phone, 12, '0')
WHERE phone ~ '^\+84[0-9]{7,8}$';

UPDATE user_addresses
SET phone = rpad(phone, 12, '0')
WHERE phone ~ '^\+84[0-9]{7,8}$';

UPDATE orders
SET address_phone = rpad(address_phone, 12, '0')
WHERE address_phone ~ '^\+84[0-9]{7,8}$';

UPDATE merchants
SET contact_phone = rpad(contact_phone, 12, '0')
WHERE contact_phone ~ '^\+84[0-9]{7,8}$';

UPDATE warehouses
SET pickup_phone = rpad(pickup_phone, 12, '0')
WHERE pickup_phone ~ '^\+84[0-9]{7,8}$';
