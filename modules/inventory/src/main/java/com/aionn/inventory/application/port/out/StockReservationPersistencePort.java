package com.aionn.inventory.application.port.out;

import com.aionn.inventory.domain.model.StockReservation;
import com.aionn.inventory.application.dto.common.PageResult;
import com.aionn.sharedkernel.domain.vo.OffsetPagination;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface StockReservationPersistencePort {

    StockReservation save(StockReservation reservation);

    Optional<StockReservation> findById(String reservationId);

    Optional<StockReservation> lockForUpdate(String reservationId);

    Optional<StockReservation> findActiveReservation(String orderId, String skuId, String warehouseId);

    List<StockReservation> findExpired(Instant now, int limit);

    PageResult<StockReservation> search(String status, String search, OffsetPagination pagination);
}
