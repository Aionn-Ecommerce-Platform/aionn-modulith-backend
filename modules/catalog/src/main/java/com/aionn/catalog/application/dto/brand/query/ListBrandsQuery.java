package com.aionn.catalog.application.dto.brand.query;

import com.aionn.sharedkernel.domain.vo.OffsetPagination;

public record ListBrandsQuery(OffsetPagination pagination, String search, String status) {

    public ListBrandsQuery(OffsetPagination pagination) {
        this(pagination, null, null);
    }
}
