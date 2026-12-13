-- Keep demo pickup addresses consistent with the GHN location codes written by
-- V900.3.1. GHN receives the ward and province names from the codes, so the
-- stored street line should not carry an outdated locality suffix.
UPDATE warehouses
SET address = btrim(regexp_replace(
        address,
        ',\s*(phường|xã|thị trấn|quận|huyện|thị xã|thành phố|tp\.?|tỉnh|p\.|q\.|tx\.|ward|district|dist\.?|province|city|hcmc|ho chi minh|vietnam|vn)(\s|\.|,|$).*$',
        '',
        'i')),
    updated_at = NOW()
WHERE address IS NOT NULL
  AND address ~* ',\s*(phường|xã|thị trấn|quận|huyện|thị xã|thành phố|tp\.?|tỉnh|p\.|q\.|tx\.|ward|district|dist\.?|province|city|hcmc|ho chi minh|vietnam|vn)(\s|\.|,|$)';
