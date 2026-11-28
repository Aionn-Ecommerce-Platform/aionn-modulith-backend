package com.aionn.catalog.infrastructure.persistence.adapter.merchant;

import com.aionn.catalog.application.port.out.merchant.MerchantPersistencePort;
import com.aionn.catalog.domain.model.Merchant;
import com.aionn.catalog.infrastructure.persistence.entity.MerchantEntity;
import com.aionn.catalog.infrastructure.persistence.mapper.MerchantDomainMapper;
import com.aionn.catalog.infrastructure.persistence.repository.merchant.MerchantRepository;
import com.aionn.sharedkernel.domain.vo.OffsetPagination;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.time.Instant;

@Component
@RequiredArgsConstructor
public class MerchantPersistenceAdapter implements MerchantPersistencePort {

    private final MerchantRepository jpa;
    private final MerchantDomainMapper mapper;

    @Override
    public Merchant save(Merchant merchant) {
        MerchantEntity entity = mapper.toEntity(merchant);
        jpa.findById(merchant.getMerchantId()).ifPresent(existing -> entity.setVersion(existing.getVersion()));
        var saved = jpa.save(entity);
        return mapper.toDomain(saved);
    }

    @Override
    public Optional<Merchant> findById(String merchantId) {
        return jpa.findById(merchantId).map(mapper::toDomain);
    }

    @Override
    public Map<String, Merchant> findByIds(Collection<String> merchantIds) {
        if (merchantIds == null || merchantIds.isEmpty()) {
            return Map.of();
        }
        Map<String, Merchant> merchants = new LinkedHashMap<>();
        jpa.findAllById(merchantIds).forEach(entity ->
                merchants.put(entity.getMerchantId(), mapper.toDomain(entity)));
        return merchants;
    }

    @Override
    public Optional<Merchant> findByOwnerId(String ownerId) {
        return jpa.findByOwnerId(ownerId).map(mapper::toDomain);
    }

    @Override
    public boolean existsByOwnerId(String ownerId) {
        return jpa.existsByOwnerId(ownerId);
    }

    @Override
    public List<Merchant> list(OffsetPagination pagination) {
        return jpa.findAllForStorefront(
                        PageRequest.of(pagination.page(), pagination.size()))
                .stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    public long count() {
        return jpa.count();
    }

    @Override
    public long countByStatus(String status) {
        return status == null || status.isBlank() ? 0 : jpa.countByStatus(status);
    }

    @Override
    public List<SignupPoint> countSignupsByDay(Instant from, Instant to) {
        return jpa.countSignupsByDay(from, to).stream()
                .map(row -> new SignupPoint(row.getDay(), row.getCount() == null ? 0 : row.getCount()))
                .toList();
    }

    @Override
    public MerchantPage search(OffsetPagination pagination, String search, String provinceCode) {
        String normalized = search == null || search.isBlank() ? null : search.trim().toLowerCase();
        String pattern = normalized == null ? null : "%" + normalized + "%";
        String province = provinceCode == null || provinceCode.isBlank() ? null : provinceCode.trim();
        var page = jpa.searchStorefront(
                pattern,
                province,
                PageRequest.of(pagination.page(), pagination.size()));
        return new MerchantPage(
                page.stream().map(mapper::toDomain).toList(),
                page.getTotalElements());
    }
}
