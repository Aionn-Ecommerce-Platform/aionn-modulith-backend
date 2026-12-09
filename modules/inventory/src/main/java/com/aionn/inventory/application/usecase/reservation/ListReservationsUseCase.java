package com.aionn.inventory.application.usecase.reservation;

import com.aionn.inventory.application.dto.common.PageResult;
import com.aionn.inventory.application.dto.reservation.result.ReservationResult;
import com.aionn.inventory.application.mapper.ReservationResultMapper;
import com.aionn.inventory.application.port.in.reservation.ListReservationsInputPort;
import com.aionn.inventory.application.service.StockReservationService;
import com.aionn.sharedkernel.domain.vo.OffsetPagination;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ListReservationsUseCase implements ListReservationsInputPort {

    private final StockReservationService stockReservationService;
    private final ReservationResultMapper reservationResultMapper;

    @Override
    @Transactional(readOnly = true)
    public PageResult<ReservationResult> execute(String status, String search, OffsetPagination pagination) {
        var page = stockReservationService.list(status, search, pagination);
        return new PageResult<>(
                reservationResultMapper.toResults(page.content()),
                page.page(),
                page.size(),
                page.returned(),
                page.totalElements());
    }
}
