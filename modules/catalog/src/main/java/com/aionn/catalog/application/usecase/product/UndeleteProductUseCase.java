package com.aionn.catalog.application.usecase.product;

import com.aionn.catalog.application.dto.product.command.UndeleteProductCommand;
import com.aionn.catalog.application.dto.product.result.ProductResult;
import com.aionn.catalog.application.mapper.ProductResultMapper;
import com.aionn.catalog.application.port.in.product.UndeleteProductInputPort;
import com.aionn.catalog.application.service.ProductDeletionService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class UndeleteProductUseCase implements UndeleteProductInputPort {

    private final ProductDeletionService productDeletionService;
    private final ProductResultMapper productResultMapper;

    @Override
    public ProductResult execute(UndeleteProductCommand command) {
        return productResultMapper.toResult(productDeletionService.undelete(command));
    }
}
