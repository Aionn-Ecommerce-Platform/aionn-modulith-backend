UPDATE warehouses w
SET pickup_name = COALESCE(NULLIF(w.pickup_name, ''), NULLIF(m.name, ''), 'Demo pickup'),
    pickup_phone = COALESCE(NULLIF(w.pickup_phone, ''), NULLIF(m.contact_phone, ''), '+84900000000'),
    province_code = COALESCE(NULLIF(w.province_code, ''), '79'),
    district_code = COALESCE(NULLIF(w.district_code, ''), '760'),
    ward_code = COALESCE(NULLIF(w.ward_code, ''), '26743'),
    updated_at = NOW()
FROM merchants m
WHERE w.merchant_id = m.merchant_id
  AND (w.pickup_name IS NULL OR w.pickup_name = ''
    OR w.pickup_phone IS NULL OR w.pickup_phone = ''
    OR w.province_code IS NULL OR w.province_code = ''
    OR w.district_code IS NULL OR w.district_code = ''
    OR w.ward_code IS NULL OR w.ward_code = '');

UPDATE warehouses
SET ward_code = '26743',
    updated_at = NOW()
WHERE province_code = '79'
  AND district_code = '760'
  AND ward_code = '26740';
