package com.aionn.identity.adapter.rest.controller;

import com.aionn.identity.adapter.rest.mapper.kyc.ShuftiWebhookDtoMapper;
import com.aionn.identity.application.port.in.kyc.HandleShuftiWebhookInputPort;
import com.aionn.platform.web.response.ApiResponse;
import io.swagger.v3.oas.annotations.Hidden;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Hidden
@RestController
@RequestMapping("/api/v1/kyc/webhooks")
@RequiredArgsConstructor
public class ShuftiWebhookController {

    private final ShuftiWebhookDtoMapper webhookDtoMapper;
    private final HandleShuftiWebhookInputPort handleShuftiWebhookInputPort;

    @PostMapping("/shufti")
    public ResponseEntity<ApiResponse<Void>> handleShuftiWebhook(
            @RequestHeader(name = "Signature", required = false) String signature,
            @RequestBody byte[] rawBody) throws Exception {
        handleShuftiWebhookInputPort.execute(
                webhookDtoMapper.toCommand(rawBody, signature));

        return ResponseEntity.ok(ApiResponse.success("Shufti webhook processed"));
    }
}
