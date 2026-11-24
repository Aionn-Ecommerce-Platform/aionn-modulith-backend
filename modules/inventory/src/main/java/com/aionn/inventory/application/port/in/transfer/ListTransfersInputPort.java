package com.aionn.inventory.application.port.in.transfer;

import com.aionn.inventory.application.dto.common.PageResult;
import com.aionn.inventory.application.dto.transfer.result.StockTransferResult;
import com.aionn.sharedkernel.domain.vo.OffsetPagination;

public interface ListTransfersInputPort {
    PageResult<StockTransferResult> execute(String ownerId, String status, OffsetPagination pagination);
}
