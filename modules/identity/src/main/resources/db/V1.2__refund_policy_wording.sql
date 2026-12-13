-- Refund wording must not promise the undiscounted line total: the merchant
-- approves an amount capped by what the buyer actually paid after discounts.
UPDATE legal_documents
SET sections = jsonb_set(
        sections,
        '{4,body}',
        to_jsonb('Số tiền hoàn do người bán duyệt trên cơ sở giá trị hàng thực trả sau khi trừ giảm giá, không vượt quá số tiền đã thanh toán cho các sản phẩm được trả và không bao gồm phí vận chuyển. Đơn thanh toán trực tuyến được hoàn qua phương thức đã dùng; đơn COD được ghi nhận hoàn tiền theo quy trình của sàn. Không có cam kết hoàn tiền tức thì.'::text)
    ),
    updated_at = NOW()
WHERE document_type = 'RETURNS_POLICY'
  AND locale = 'vi'
  AND sections -> 4 ->> 'title' = 'Hoàn tiền';

UPDATE legal_documents
SET sections = jsonb_set(
        sections,
        '{4,body}',
        to_jsonb('The merchant approves the refund based on the amount actually paid for the returned goods after discounts, capped at the paid value of those goods, and excluding shipping fees. Prepaid orders are refunded through the original payment method; COD orders are recorded as refunded under the platform process. No instant refund is promised.'::text)
    ),
    updated_at = NOW()
WHERE document_type = 'RETURNS_POLICY'
  AND locale = 'en'
  AND sections -> 4 ->> 'title' = 'Refunds';
