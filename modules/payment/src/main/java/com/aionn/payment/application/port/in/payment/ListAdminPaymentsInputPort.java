package com.aionn.payment.application.port.in.payment;

import com.aionn.payment.application.dto.common.PageResult;
import com.aionn.payment.application.dto.payment.query.ListAdminPaymentsQuery;
import com.aionn.payment.application.dto.payment.result.PaymentResult;

public interface ListAdminPaymentsInputPort {
    PageResult<PaymentResult> execute(ListAdminPaymentsQuery query);
}
