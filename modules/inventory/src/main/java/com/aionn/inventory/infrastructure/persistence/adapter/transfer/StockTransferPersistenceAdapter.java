package com.aionn.inventory.infrastructure.persistence.adapter.transfer;

import com.aionn.inventory.application.port.out.StockTransferPersistencePort;
import com.aionn.inventory.application.dto.common.PageResult;
import com.aionn.sharedkernel.domain.vo.OffsetPagination;
import com.aionn.inventory.domain.model.StockTransfer;
import com.aionn.inventory.infrastructure.persistence.entity.StockTransferEntity;
import com.aionn.inventory.infrastructure.persistence.mapper.StockTransferDomainMapper;
import com.aionn.inventory.infrastructure.persistence.repository.StockTransferRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class StockTransferPersistenceAdapter implements StockTransferPersistencePort {

    private final StockTransferRepository jpa;
    private final StockTransferDomainMapper mapper;

    @Override
    public StockTransfer save(StockTransfer transfer) {
        StockTransferEntity existing = jpa.findById(transfer.getTransferId()).orElse(null);
        StockTransferEntity entity = mapper.toEntity(transfer, existing);
        return mapper.toDomain(jpa.save(entity));
    }

    @Override
    public Optional<StockTransfer> findById(String transferId) {
        return jpa.findById(transferId).map(mapper::toDomain);
    }

    @Override
    public PageResult<StockTransfer> findByMerchant(
            String merchantId, String status, OffsetPagination pagination) {
        var pageable = PageRequest.of(pagination.page(), pagination.size());
        var page = status == null || status.isBlank()
                ? jpa.findByMerchantIdOrderByInitiatedAtDesc(merchantId, pageable)
                : jpa.findByMerchantIdAndStatusOrderByInitiatedAtDesc(
                        merchantId, status.trim().toUpperCase(), pageable);
        return new PageResult<>(
                page.getContent().stream().map(mapper::toDomain).toList(),
                page.getNumber(),
                page.getSize(),
                page.getNumberOfElements(),
                page.getTotalElements());
    }
}

