-- Demo auto-reply greetings were seeded with the merchant id instead of the
-- store name. Replace the id with the real store name for every row that
-- still contains it so merchants do not see a technical identifier in the
-- message sent to customers.
UPDATE chat_merchant_auto_replies ar
SET greeting = replace(ar.greeting, ar.merchant_id, m.name),
    updated_at = NOW()
FROM merchants m
WHERE m.merchant_id = ar.merchant_id
  AND ar.greeting LIKE '%' || ar.merchant_id || '%';
