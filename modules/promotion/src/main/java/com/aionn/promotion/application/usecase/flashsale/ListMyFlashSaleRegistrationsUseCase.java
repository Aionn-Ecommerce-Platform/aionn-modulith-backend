package com.aionn.promotion.application.usecase.flashsale;

import com.aionn.promotion.application.dto.flashsale.result.FlashSaleRegistrationResult;
import com.aionn.promotion.application.mapper.FlashSaleResultMapper;
import com.aionn.promotion.application.port.in.flashsale.ListMyFlashSaleRegistrationsInputPort;
import com.aionn.promotion.application.service.FlashSaleService;
import com.aionn.promotion.domain.valueobject.FlashSaleRegistrationStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class ListMyFlashSaleRegistrationsUseCase implements ListMyFlashSaleRegistrationsInputPort {

    private final FlashSaleService flashSaleService;
    private final FlashSaleResultMapper flashSaleResultMapper;

    @Override
    @Transactional(readOnly = true)
    public List<FlashSaleRegistrationResult> execute(String ownerId, FlashSaleRegistrationStatus status,
            String search, int limit) {
        return flashSaleResultMapper.toResults(flashSaleService.listByMerchant(ownerId, status, search, limit));
    }
}
