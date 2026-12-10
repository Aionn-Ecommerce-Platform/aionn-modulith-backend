package com.aionn.catalog.infrastructure.persistence.adapter.brand;

import com.aionn.catalog.application.port.out.brand.BrandPersistencePort;
import com.aionn.catalog.domain.model.Brand;
import com.aionn.catalog.domain.valueobject.ProductStatus;
import com.aionn.catalog.infrastructure.persistence.entity.BrandEntity;
import com.aionn.catalog.infrastructure.persistence.mapper.BrandDomainMapper;
import com.aionn.catalog.infrastructure.persistence.repository.brand.BrandRepository;
import com.aionn.catalog.infrastructure.persistence.repository.product.ProductRepository;
import com.aionn.sharedkernel.domain.vo.OffsetPagination;
import lombok.RequiredArgsConstructor;
import org.springframework.data.core.TypedPropertyPath;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

@Component
@RequiredArgsConstructor
public class BrandPersistenceAdapter implements BrandPersistencePort {

    private final BrandRepository jpa;
    private final ProductRepository productJpa;
    private final BrandDomainMapper mapper;

    @Override
    public Brand save(Brand brand) {
        Objects.requireNonNull(brand, "brand");
        BrandEntity entity = mapper.toEntity(brand);
        jpa.findById(brand.getBrandId()).ifPresent(existing -> entity.setVersion(existing.getVersion()));
        var saved = jpa.save(entity);
        return mapper.toDomain(saved);
    }

    @Override
    public Optional<Brand> findById(String brandId) {
        return jpa.findById(brandId).map(mapper::toDomain);
    }

    @Override
    public boolean existsByName(String name) {
        return jpa.existsByNameIgnoreCase(name);
    }

    @Override
    public boolean hasActiveProducts(String brandId) {
        return productJpa.existsByBrandIdAndStatus(brandId, ProductStatus.PUBLISHED.name());
    }

    @Override
    public List<Brand> list(OffsetPagination pagination) {
        return list(pagination, null, null);
    }

    @Override
    public List<Brand> list(OffsetPagination pagination, String search, String status) {
        return jpa.search(normalizeSearch(search), normalizeStatus(status),
                PageRequest.of(pagination.page(), pagination.size(),
                        Sort.by(Sort.Direction.DESC, TypedPropertyPath.path(BrandEntity::getCreatedAt))
                                .and(Sort.by(Sort.Direction.ASC, TypedPropertyPath.path(BrandEntity::getBrandId)))))
                .stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    public long count() {
        return count(null, null);
    }

    @Override
    public long count(String search, String status) {
        return jpa.countSearch(normalizeSearch(search), normalizeStatus(status));
    }

    private static String normalizeSearch(String search) {
        return search == null || search.isBlank() ? null : "%" + search.trim().toLowerCase() + "%";
    }

    private static String normalizeStatus(String status) {
        return status == null || status.isBlank() ? null : status.trim().toUpperCase();
    }
}
