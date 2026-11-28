package com.aionn.catalog.application.usecase.product;

import com.aionn.catalog.application.dto.product.command.DeleteProductCommand;
import com.aionn.catalog.application.dto.product.result.ProductResult;
import com.aionn.catalog.application.mapper.ProductResultMapper;
import com.aionn.catalog.application.port.in.product.DeleteProductInputPort;
import com.aionn.catalog.application.service.ProductDeletionService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class DeleteProductUseCase implements DeleteProductInputPort {

    private final ProductDeletionService productDeletionService;
    private final ProductResultMapper productResultMapper;

    @Override
    public ProductResult execute(DeleteProductCommand command) {
        return productResultMapper.toResult(productDeletionService.delete(command));
    }
}
