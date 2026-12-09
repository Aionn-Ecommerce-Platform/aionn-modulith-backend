package com.aionn.inventory.infrastructure.persistence.adapter.warehouse;

import com.aionn.contracts.port.catalog.MerchantDirectoryQueryPort;
import com.aionn.inventory.application.dto.common.PageResult;
import com.aionn.inventory.application.port.out.WarehousePersistencePort;
import com.aionn.inventory.domain.model.Warehouse;
import com.aionn.inventory.domain.valueobject.WarehouseStatus;
import com.aionn.inventory.infrastructure.persistence.entity.WarehouseEntity;
import com.aionn.inventory.infrastructure.persistence.mapper.WarehouseDomainMapper;
import com.aionn.inventory.infrastructure.persistence.repository.WarehouseRepository;
import com.aionn.sharedkernel.domain.vo.OffsetPagination;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class WarehousePersistenceAdapter implements WarehousePersistencePort {

    private final WarehouseRepository jpa;
    private final WarehouseDomainMapper mapper;
    private final MerchantDirectoryQueryPort merchantDirectoryQueryPort;

    @Override
    public Warehouse save(Warehouse warehouse) {
        WarehouseEntity existing = jpa.findById(warehouse.getWarehouseId()).orElse(null);
        WarehouseEntity entity = mapper.toEntity(warehouse, existing);
        return mapper.toDomain(jpa.save(entity));
    }

    @Override
    public Optional<Warehouse> findById(String warehouseId) {
        return jpa.findById(warehouseId).map(mapper::toDomain);
    }

    @Override
    public List<Warehouse> findByMerchantOrderByPriority(String merchantId) {
        return jpa.findByMerchantIdOrderByPriorityLevelDesc(merchantId).stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    public PageResult<Warehouse> searchByMerchant(
            String merchantId, String status, String search, OffsetPagination pagination) {
        var page = jpa.searchByMerchant(
                        merchantId,
                        status != null && !status.isBlank() ? status : "",
                        search != null && !search.isBlank()
                                ? "%" + search.trim().toLowerCase() + "%"
                                : "%",
                        PageRequest.of(pagination.page(), pagination.size()))
                .map(mapper::toDomain);
        return new PageResult<>(page.getContent(), page.getNumber(), page.getSize(),
                page.getNumberOfElements(), page.getTotalElements());
    }

    @Override
    public PageResult<Warehouse> searchAll(String status, String search, OffsetPagination pagination) {
        String statusFilter = status != null && !status.isBlank() ? status : "";
        String normalizedSearch = search == null || search.isBlank() ? null : search.trim();
        String pattern = normalizedSearch == null
                ? "%"
                : "%" + normalizedSearch.toLowerCase(Locale.ROOT) + "%";
        PageRequest pageRequest = PageRequest.of(pagination.page(), pagination.size());

        var page = (normalizedSearch == null
                ? jpa.searchAll(statusFilter, pattern, pageRequest)
                : searchIncludingMerchantName(statusFilter, normalizedSearch, pattern, pageRequest))
                .map(mapper::toDomain);
        return new PageResult<>(page.getContent(), page.getNumber(), page.getSize(),
                page.getNumberOfElements(), page.getTotalElements());
    }

    private Page<WarehouseEntity> searchIncludingMerchantName(
            String status, String search, String pattern, PageRequest pageRequest) {
        List<String> merchantIds = merchantDirectoryQueryPort.findMerchantIdsByName(search, 200);
        return merchantIds.isEmpty()
                ? jpa.searchAll(status, pattern, pageRequest)
                : jpa.searchAllByMerchantIds(status, pattern, merchantIds, pageRequest);
    }

    @Override
    public long countByMerchant(String merchantId) {
        return jpa.countByMerchantId(merchantId);
    }

    @Override
    public long countByMerchantAndStatus(String merchantId, WarehouseStatus status) {
        return jpa.countByMerchantIdAndStatus(merchantId, status.name());
    }
}

