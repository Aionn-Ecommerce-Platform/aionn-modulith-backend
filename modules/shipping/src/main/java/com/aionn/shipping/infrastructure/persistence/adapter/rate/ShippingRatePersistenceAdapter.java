package com.aionn.shipping.infrastructure.persistence.adapter.rate;

import com.aionn.shipping.application.dto.common.PageResult;
import com.aionn.shipping.application.port.out.ShippingRatePersistencePort;
import com.aionn.shipping.domain.model.ShippingRate;
import com.aionn.shipping.infrastructure.persistence.entity.ShippingRateEntity;
import com.aionn.shipping.infrastructure.persistence.mapper.ShippingRateDomainMapper;
import com.aionn.shipping.infrastructure.persistence.repository.ShippingRateRepository;
import com.aionn.sharedkernel.domain.vo.OffsetPagination;
import lombok.RequiredArgsConstructor;
import org.springframework.data.core.TypedPropertyPath;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class ShippingRatePersistenceAdapter implements ShippingRatePersistencePort {

    private final ShippingRateRepository jpa;
    private final ShippingRateDomainMapper mapper;

    @Override
    public ShippingRate save(ShippingRate rate) {
        ShippingRateEntity existing = jpa.findById(rate.getRateId()).orElse(null);
        return mapper.toDomain(jpa.save(mapper.toEntity(rate, existing)));
    }

    @Override
    public Optional<ShippingRate> findById(String rateId) {
        return jpa.findById(rateId).map(mapper::toDomain);
    }

    @Override
    public Optional<ShippingRate> findByZoneCode(String zoneCode) {
        return jpa.findByZoneCode(zoneCode).map(mapper::toDomain);
    }

    @Override
    public PageResult<ShippingRate> searchByZone(String zoneCode, OffsetPagination pagination) {
        Page<ShippingRate> page = jpa.findByZoneCodeContainingIgnoreCase(
                        zoneCode != null ? zoneCode.trim() : "",
                        PageRequest.of(pagination.page(), pagination.size(),
                                Sort.by(Sort.Direction.DESC,
                                        TypedPropertyPath.path(ShippingRateEntity::getUpdatedAt))))
                .map(mapper::toDomain);
        return new PageResult<>(page.getContent(), page.getNumber(), page.getSize(),
                page.getNumberOfElements(), page.getTotalElements());
    }
}
