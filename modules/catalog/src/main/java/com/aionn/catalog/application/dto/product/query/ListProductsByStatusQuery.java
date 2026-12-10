package com.aionn.catalog.application.dto.product.query;

import com.aionn.catalog.domain.valueobject.ProductStatus;
import com.aionn.sharedkernel.application.query.Query;
import com.aionn.sharedkernel.domain.vo.OffsetPagination;

public record ListProductsByStatusQuery(ProductStatus status, String search,
        OffsetPagination pagination) implements Query {

    public ListProductsByStatusQuery(ProductStatus status, OffsetPagination pagination) {
        this(status, null, pagination);
    }
}
