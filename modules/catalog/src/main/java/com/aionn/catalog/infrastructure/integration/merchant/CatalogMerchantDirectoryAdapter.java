package com.aionn.catalog.infrastructure.integration.merchant;

import com.aionn.catalog.infrastructure.persistence.repository.merchant.MerchantRepository;
import com.aionn.contracts.port.catalog.MerchantDirectoryQueryPort;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;

@Component
@RequiredArgsConstructor
public class CatalogMerchantDirectoryAdapter implements MerchantDirectoryQueryPort {

    private static final int MAX_RESULTS = 200;

    private final MerchantRepository merchantRepository;

    @Override
    @Transactional(readOnly = true)
    public List<String> findMerchantIdsByName(String query, int limit) {
        if (query == null || query.isBlank()) {
            return List.of();
        }
        int capped = Math.min(Math.max(limit, 1), MAX_RESULTS);
        String pattern = "%" + query.trim().toLowerCase(Locale.ROOT) + "%";
        return merchantRepository.findIdsByName(pattern, PageRequest.of(0, capped));
    }
}
