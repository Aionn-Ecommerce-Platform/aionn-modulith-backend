package com.aionn.shipping.infrastructure.carrier;

import com.aionn.shipping.domain.exception.ShippingErrorCode;
import com.aionn.shipping.domain.exception.ShippingException;
import com.aionn.shipping.domain.valueobject.ShipmentAddress;
import com.aionn.shipping.infrastructure.carrier.config.GhnProperties;
import com.aionn.contracts.port.identity.AddressLookupPort;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

@Slf4j
@Component
@RequiredArgsConstructor
public class GhnAddressResolver {

    private static final String PROVINCE_PATH = "/shiip/public-api/master-data/province";
    private static final String DISTRICT_PATH = "/shiip/public-api/master-data/district";
    private static final String WARD_PATH = "/shiip/public-api/master-data/ward";
    private static final String PROVINCE_NEW_PATH = "/shiip/public-api/v3/master-data/province/all";
    private static final String WARD_NEW_PATH = "/shiip/public-api/v3/master-data/ward/all-by-province-id";

    /**
     * Legacy three-level wards that the 2025 reorganisation replaced with new
     * two-level wards. Identity still stores the legacy catalogue, so map the
     * common central wards to their new GHN names before falling back to the
     * old district name.
     */
    private static final Map<String, String> NEW_WARD_ALIASES = Map.of(
            "bennghe", "saigon",
            "benthanh", "benthanh",
            "tandinh", "tandinh");

    private final GhnProperties properties;
    private final AddressLookupPort addressLookupPort;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    private final AtomicReference<List<JsonNode>> provincesCache = new AtomicReference<>();
    private final Map<Integer, List<JsonNode>> districtsByProvince = new ConcurrentHashMap<>();
    private final Map<Integer, List<JsonNode>> wardsByDistrict = new ConcurrentHashMap<>();
    private final AtomicReference<List<JsonNode>> provincesNewCache = new AtomicReference<>();
    private final Map<Integer, List<JsonNode>> wardsNewByProvince = new ConcurrentHashMap<>();

    public ResolvedGhn resolve(ShipmentAddress address) {
        if (address == null) {
            throw new ShippingException(ShippingErrorCode.INVALID_ARGUMENT, "address is required");
        }
        AddressLookupPort.ResolvedAddress vn = addressLookupPort
                .resolve(address.provinceCode(), address.districtId(), address.wardCode())
                .orElseThrow(() -> new ShippingException(ShippingErrorCode.INVALID_ARGUMENT,
                        "Unknown VN address (province=" + address.provinceCode()
                                + ", district=" + address.districtId()
                                + ", ward=" + address.wardCode() + ")"));

        JsonNode district = null;
        JsonNode ward = null;
        int provinceId = -1;
        int districtId = -1;
        List<JsonNode> provinceCandidates = matchAllByPrimaryThenAlias(
                provinces(), "ProvinceName", normalize(vn.provinceName()));
        if (provinceCandidates.isEmpty()) {
            throw noMatch("province", vn.provinceName(), vn.provinceCode(), null);
        }
        for (JsonNode candidate : provinceCandidates) {
            int candidateProvinceId = candidate.get("ProvinceID").asInt();
            Optional<JsonNode> candidateDistrict = matchDistrict(candidateProvinceId, vn);
            if (candidateDistrict.isEmpty()) {
                continue;
            }
            int candidateDistrictId = candidateDistrict.get().get("DistrictID").asInt();
            Optional<JsonNode> candidateWard = matchWard(candidateDistrictId, vn);
            if (candidateWard.isEmpty()) {
                if (district == null) {
                    district = candidateDistrict.get();
                    provinceId = candidateProvinceId;
                    districtId = candidateDistrictId;
                }
                continue;
            }
            district = candidateDistrict.get();
            ward = candidateWard.get();
            provinceId = candidateProvinceId;
            districtId = candidateDistrictId;
            break;
        }
        if (district == null) {
            throw noMatch("district", vn.districtName(), vn.districtCode(),
                    " in province " + vn.provinceName());
        }
        if (ward == null) {
            throw noMatch("ward", vn.wardName(), vn.wardCode(),
                    " in district " + vn.districtName());
        }
        String ghnWardCode = ward.get("WardCode").asText();

        return new ResolvedGhn(provinceId, districtId, ghnWardCode,
                vn.provinceName(), vn.districtName(), vn.wardName());
    }

    /**
     * Resolve an address against GHN's current 2-level catalogue (province +
     * ward, no district). New wards often absorb the old district name, so when
     * the old ward has no direct match we fall back to the old district name.
     */
    public ResolvedGhnNew resolveNew(ShipmentAddress address) {
        if (address == null) {
            throw new ShippingException(ShippingErrorCode.INVALID_ARGUMENT, "address is required");
        }
        AddressLookupPort.ResolvedAddress vn = addressLookupPort
                .resolve(address.provinceCode(), address.districtId(), address.wardCode())
                .orElseThrow(() -> new ShippingException(ShippingErrorCode.INVALID_ARGUMENT,
                        "Unknown VN address (province=" + address.provinceCode()
                                + ", district=" + address.districtId()
                                + ", ward=" + address.wardCode() + ")"));
        List<JsonNode> provinces = provincesNew();
        JsonNode province = matchByPrimaryThenAlias(provinces, "name", normalize(vn.provinceName()))
                .orElseThrow(() -> noMatch("province", vn.provinceName(), vn.provinceCode(), null));
        int provinceId = province.get("_id").asInt();
        List<JsonNode> wards = wardsNew(provinceId);
        String wardTarget = normalize(vn.wardName());
        String wardAlias = NEW_WARD_ALIASES.get(wardTarget);
        Optional<JsonNode> ward = matchByPrimaryThenAlias(
                wards, "name", wardAlias != null ? wardAlias : wardTarget)
                .or(() -> matchByPrimaryThenAlias(wards, "name", normalize(vn.districtName())));
        if (ward.isEmpty()) {
            throw noMatch("ward", vn.wardName(), vn.wardCode(),
                    " in province " + vn.provinceName());
        }
        return new ResolvedGhnNew(province.get("name").asText(), ward.get().get("name").asText());
    }

    private static ShippingException noMatch(String level, String name, String code, String scope) {
        return new ShippingException(ShippingErrorCode.INVALID_ARGUMENT,
                "GHN has no matching " + level + " for '" + name + "' (code " + code + ")"
                        + (scope == null ? "" : scope));
    }

    private Optional<JsonNode> matchDistrict(int provinceId, AddressLookupPort.ResolvedAddress vn) {
        List<JsonNode> all = districts(provinceId);
        Optional<JsonNode> byCode = all.stream()
                .filter(d -> codeMatches(d, vn.districtCode()))
                .findFirst();
        if (byCode.isPresent()) {
            return byCode;
        }
        return matchByPrimaryThenAlias(all, "DistrictName", normalize(vn.districtName()));
    }

    private Optional<JsonNode> matchWard(int districtId, AddressLookupPort.ResolvedAddress vn) {
        List<JsonNode> all = wards(districtId);
        Optional<JsonNode> byCode = all.stream()
                .filter(w -> codeMatches(w, vn.wardCode()))
                .findFirst();
        if (byCode.isPresent()) {
            return byCode;
        }
        return matchByPrimaryThenAlias(all, "WardName", normalize(vn.wardName()));
    }

    private static Optional<JsonNode> matchByPrimaryThenAlias(List<JsonNode> nodes, String nameField,
            String normalizedTarget) {
        if (normalizedTarget.isEmpty()) {
            return Optional.empty();
        }
        Optional<JsonNode> byPrimary = nodes.stream()
                .filter(n -> matchesPrimary(n, nameField, normalizedTarget))
                .findFirst();
        if (byPrimary.isPresent()) {
            return byPrimary;
        }
        return nodes.stream()
                .filter(n -> matchesAlias(n, normalizedTarget))
                .findFirst();
    }

    /**
     * GHN master data can contain duplicate province names (for example "Hà Nội" and
     * "Hà Nội 02"), and a duplicate may have no districts. Return every candidate in
     * priority order so resolution can fall through to the usable one.
     */
    private static List<JsonNode> matchAllByPrimaryThenAlias(List<JsonNode> nodes, String nameField,
            String normalizedTarget) {
        if (normalizedTarget.isEmpty()) {
            return List.of();
        }
        List<JsonNode> matches = new ArrayList<>();
        nodes.stream()
                .filter(n -> matchesPrimary(n, nameField, normalizedTarget))
                .forEach(matches::add);
        nodes.stream()
                .filter(n -> matchesAlias(n, normalizedTarget))
                .filter(n -> !matches.contains(n))
                .forEach(matches::add);
        return matches;
    }

    private static boolean codeMatches(JsonNode node, String vnCode) {
        if (vnCode == null || vnCode.isBlank()) {
            return false;
        }
        String trimmed = vnCode.trim();
        JsonNode gov = node.get("GovernmentCode");
        if (gov != null && !gov.isNull() && trimmed.equals(gov.asText())) {
            return true;
        }
        JsonNode code = node.get("Code");
        return code != null && !code.isNull() && trimmed.equals(code.asText());
    }

    private static boolean matchesPrimary(JsonNode node, String nameField, String normalizedTarget) {
        JsonNode primary = node.get(nameField);
        return primary != null && !primary.isNull() && normalize(primary.asText()).equals(normalizedTarget);
    }

    private static boolean matchesAlias(JsonNode node, String normalizedTarget) {
        JsonNode aliases = node.has("NameExtension") ? node.get("NameExtension") : node.get("extension_names");
        if (aliases == null || !aliases.isArray()) {
            return false;
        }
        for (JsonNode alias : aliases) {
            if (normalize(alias.asText()).equals(normalizedTarget)) {
                return true;
            }
        }
        return false;
    }

    private static String normalize(String s) {
        if (s == null) {
            return "";
        }
        String stripped = Normalizer.normalize(s, Normalizer.Form.NFD)
                .replaceAll("\\p{InCombiningDiacriticalMarks}+", "")
                .toLowerCase()
                .replace('\u0111', 'd')
                .replaceAll("\\s+", "")
                .replace(".", "");
        return stripPrefixes(stripped);
    }

    private static String stripPrefixes(String s) {
        for (String prefix : new String[] {
                "thanhpho", "tp", "tinh",
                "quan", "huyen", "thixa", "thanhph",
                "phuong", "xa", "thitran" }) {
            if (s.startsWith(prefix)) {
                return s.substring(prefix.length());
            }
        }
        return s;
    }

    private List<JsonNode> provinces() {
        List<JsonNode> snapshot = provincesCache.get();
        if (snapshot == null) {
            provincesCache.compareAndSet(null, fetchList(PROVINCE_PATH, "GET", null, "GHN provinces"));
            snapshot = provincesCache.get();
        }
        return snapshot;
    }

    private List<JsonNode> districts(int provinceId) {
        return districtsByProvince.computeIfAbsent(provinceId, id -> {
            Map<String, Object> body = new HashMap<>();
            body.put("province_id", id);
            return fetchList(DISTRICT_PATH, "POST", body, "GHN districts (province=" + id + ")");
        });
    }

    private List<JsonNode> wards(int districtId) {
        return wardsByDistrict.computeIfAbsent(districtId, id -> {
            String url = WARD_PATH + "?district_id=" + id;
            return fetchList(url, "GET", null, "GHN wards (district=" + id + ")");
        });
    }

    private List<JsonNode> provincesNew() {
        List<JsonNode> snapshot = provincesNewCache.get();
        if (snapshot == null) {
            provincesNewCache.compareAndSet(null,
                    fetchList(PROVINCE_NEW_PATH + "?offset=0&limit=200", "GET", null,
                            "GHN provinces (new)"));
            snapshot = provincesNewCache.get();
        }
        return snapshot;
    }

    private List<JsonNode> wardsNew(int provinceId) {
        return wardsNewByProvince.computeIfAbsent(provinceId, id -> fetchList(
                WARD_NEW_PATH + "?province_id=" + id + "&offset=0&limit=200", "GET", null,
                "GHN wards (new, province=" + id + ")"));
    }

    private List<JsonNode> fetchList(String pathOrUrl, String method, Map<String, Object> body, String label) {
        try {
            HttpRequest.Builder req = HttpRequest.newBuilder()
                    .uri(URI.create(properties.baseUrl() + pathOrUrl))
                    .timeout(Duration.ofSeconds(15))
                    .header("Content-Type", "application/json")
                    .header("Token", properties.token())
                    .header("ShopId", properties.shopId() == null ? "" : properties.shopId());
            if ("POST".equalsIgnoreCase(method)) {
                String json = body == null ? "{}" : objectMapper.writeValueAsString(body);
                req.POST(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8));
            } else {
                req.GET();
            }
            HttpResponse<String> response = httpClient.send(req.build(), HttpResponse.BodyHandlers.ofString());
            JsonNode root = objectMapper.readTree(response.body());
            int code = root.has("code") ? root.get("code").asInt() : response.statusCode();
            if (response.statusCode() != 200 || code != 200) {
                String message = root.has("message") ? root.get("message").asText() : response.body();
                throw new ShippingException(ShippingErrorCode.SHIPMENT_CARRIER_ERROR,
                        label + " failed: " + message);
            }
            JsonNode data = root.get("data");
            if (data == null || !data.isArray()) {
                return List.of();
            }
            List<JsonNode> list = new ArrayList<>(data.size());
            data.forEach(list::add);
            return list;
        } catch (ShippingException ex) {
            throw ex;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            log.warn("{} interrupted", label);
            throw new ShippingException(ShippingErrorCode.SHIPMENT_CARRIER_ERROR,
                    label + " interrupted");
        } catch (Exception ex) {
            log.warn("{} threw {}: {}", label, ex.getClass().getSimpleName(), ex.getMessage());
            throw new ShippingException(ShippingErrorCode.SHIPMENT_CARRIER_ERROR,
                    label + " error: " + ex.getMessage());
        }
    }

    public record ResolvedGhn(int provinceId, int districtId, String wardCode,
            String provinceName, String districtName, String wardName) {
    }

    public record ResolvedGhnNew(String provinceName, String wardName) {
    }
}
