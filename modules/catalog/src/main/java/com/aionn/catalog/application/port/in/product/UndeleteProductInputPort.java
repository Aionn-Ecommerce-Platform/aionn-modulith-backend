package com.aionn.catalog.application.port.in.product;

import com.aionn.catalog.application.dto.product.command.UndeleteProductCommand;
import com.aionn.catalog.application.dto.product.result.ProductResult;

public interface UndeleteProductInputPort {
    ProductResult execute(UndeleteProductCommand command);
}
