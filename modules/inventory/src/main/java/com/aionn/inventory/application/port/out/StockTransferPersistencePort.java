package com.aionn.inventory.application.port.out;

import com.aionn.inventory.domain.model.StockTransfer;
import com.aionn.inventory.application.dto.common.PageResult;
import com.aionn.sharedkernel.domain.vo.OffsetPagination;

import java.util.Optional;

public interface StockTransferPersistencePort {

    StockTransfer save(StockTransfer transfer);

    Optional<StockTransfer> findById(String transferId);

    PageResult<StockTransfer> findByMerchant(String merchantId, String status, OffsetPagination pagination);
}

