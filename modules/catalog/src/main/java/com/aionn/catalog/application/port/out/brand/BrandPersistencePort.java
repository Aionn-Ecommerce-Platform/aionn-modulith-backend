package com.aionn.catalog.application.port.out.brand;

import com.aionn.catalog.domain.model.Brand;
import com.aionn.sharedkernel.domain.vo.OffsetPagination;

import java.util.List;
import java.util.Optional;

public interface BrandPersistencePort {

    Brand save(Brand brand);

    Optional<Brand> findById(String brandId);

    boolean existsByName(String name);

    boolean hasActiveProducts(String brandId);

    List<Brand> list(OffsetPagination pagination);

    List<Brand> list(OffsetPagination pagination, String search, String status);

    long count();

    long count(String search, String status);
}
