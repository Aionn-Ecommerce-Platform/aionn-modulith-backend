package com.aionn.catalog.application.port.in.product;

import com.aionn.catalog.application.dto.product.result.ProductResult;

public interface AdminPublishProductInputPort {

    ProductResult execute(String productId, String adminId);
}
