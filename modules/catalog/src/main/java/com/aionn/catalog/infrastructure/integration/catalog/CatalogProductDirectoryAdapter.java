package com.aionn.catalog.infrastructure.integration.catalog;

import com.aionn.catalog.infrastructure.persistence.repository.product.ProductRepository;
import com.aionn.contracts.port.catalog.ProductDirectoryQueryPort;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;

@Component
@RequiredArgsConstructor
public class CatalogProductDirectoryAdapter implements ProductDirectoryQueryPort {

    private static final int MAX_RESULTS = 200;

    private final ProductRepository productRepository;

    @Override
    @Transactional(readOnly = true)
    public List<String> findProductIdsByName(String query, int limit) {
        if (query == null || query.isBlank()) {
            return List.of();
        }
        int capped = Math.min(Math.max(limit, 1), MAX_RESULTS);
        String pattern = "%" + query.trim().toLowerCase(Locale.ROOT) + "%";
        return productRepository.findIdsByName(pattern, PageRequest.of(0, capped));
    }
}
