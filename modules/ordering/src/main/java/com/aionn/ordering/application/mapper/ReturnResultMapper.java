package com.aionn.ordering.application.mapper;

import com.aionn.ordering.application.dto.returns.result.ReturnResult;
import com.aionn.ordering.domain.model.OrderReturn;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import java.util.List;

@Mapper(componentModel = "spring")
public interface ReturnResultMapper {

    @Mapping(target = "refundAmount", expression = "java(orderReturn.getRefundAmount() == null ? null : orderReturn.getRefundAmount().amount())")
    @Mapping(target = "currency", expression = "java(orderReturn.getRefundAmount() == null ? null : orderReturn.getRefundAmount().currency())")
    @Mapping(target = "status", expression = "java(orderReturn.getStatus().name())")
    @Mapping(target = "reasonType", expression = "java(orderReturn.getReasonType().name())")
    @Mapping(target = "refundStatus", expression = "java(orderReturn.getRefundStatus().name())")
    @Mapping(target = "evidenceUrls", expression = "java(orderReturn.evidenceUrls())")
    @Mapping(target = "recipientName", ignore = true)
    @Mapping(target = "recipientPhone", ignore = true)
    ReturnResult toResult(OrderReturn orderReturn);

    @Mapping(target = "refundAmount", expression = "java(orderReturn.getRefundAmount() == null ? null : orderReturn.getRefundAmount().amount())")
    @Mapping(target = "currency", expression = "java(orderReturn.getRefundAmount() == null ? null : orderReturn.getRefundAmount().currency())")
    @Mapping(target = "status", expression = "java(orderReturn.getStatus().name())")
    @Mapping(target = "reasonType", expression = "java(orderReturn.getReasonType().name())")
    @Mapping(target = "refundStatus", expression = "java(orderReturn.getRefundStatus().name())")
    @Mapping(target = "evidenceUrls", expression = "java(orderReturn.evidenceUrls())")
    @Mapping(target = "recipientName", source = "recipientName")
    @Mapping(target = "recipientPhone", source = "recipientPhone")
    ReturnResult toResult(OrderReturn orderReturn, String recipientName, String recipientPhone);

    List<ReturnResult> toResults(List<OrderReturn> orderReturns);
}
