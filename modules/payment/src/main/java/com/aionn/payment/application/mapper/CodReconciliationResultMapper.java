package com.aionn.payment.application.mapper;

import com.aionn.payment.application.dto.payout.result.CodReconciliationResult;
import com.aionn.payment.domain.model.CodReconciliation;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import java.util.List;

@Mapper(componentModel = "spring")
public interface CodReconciliationResultMapper {

    @Mapping(target = "status", expression = "java(cod.getStatus().name())")
    CodReconciliationResult toResult(CodReconciliation cod);

    List<CodReconciliationResult> toResults(List<CodReconciliation> rows);
}
