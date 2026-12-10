package com.aionn.inventory.application.usecase.transfer;

import com.aionn.inventory.application.dto.common.PageResult;
import com.aionn.inventory.application.dto.transfer.result.StockTransferResult;
import com.aionn.inventory.application.mapper.StockTransferResultMapper;
import com.aionn.inventory.application.port.in.transfer.ListTransfersInputPort;
import com.aionn.inventory.application.service.StockTransferService;
import com.aionn.inventory.domain.model.StockTransfer;
import com.aionn.sharedkernel.domain.vo.OffsetPagination;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ListTransfersUseCase implements ListTransfersInputPort {

    private final StockTransferService stockTransferService;
    private final StockTransferResultMapper stockTransferResultMapper;

    @Override
    @Transactional(readOnly = true)
    public PageResult<StockTransferResult> execute(
            String ownerId, String status, OffsetPagination pagination) {
        PageResult<StockTransfer> page = stockTransferService.listForOwner(ownerId, status, pagination);
        return new PageResult<>(
                stockTransferResultMapper.toResults(page.content()),
                page.page(),
                page.size(),
                page.returned(),
                page.totalElements());
    }
}
