package com.aionn.inventory.infrastructure.persistence.repository;

import com.aionn.inventory.infrastructure.persistence.entity.StockTransferEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StockTransferRepository extends JpaRepository<StockTransferEntity, String> {

    Page<StockTransferEntity> findByMerchantIdOrderByInitiatedAtDesc(String merchantId, Pageable pageable);

    Page<StockTransferEntity> findByMerchantIdAndStatusOrderByInitiatedAtDesc(
            String merchantId, String status, Pageable pageable);
}

