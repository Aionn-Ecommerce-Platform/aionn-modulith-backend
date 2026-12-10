package com.aionn.inventory.application.port.in.reservation;

import com.aionn.inventory.application.dto.common.PageResult;
import com.aionn.inventory.application.dto.reservation.result.ReservationResult;
import com.aionn.sharedkernel.domain.vo.OffsetPagination;

public interface ListReservationsInputPort {

    PageResult<ReservationResult> execute(String status, String search, OffsetPagination pagination);
}
