package com.aionn.inventory.adapter.rest.support;

import com.aionn.contracts.port.catalog.MerchantOwnershipVerifierPort;






public class MockOwnershipVerifier implements MerchantOwnershipVerifierPort {

    private boolean allow = true;

    public void allow(boolean allow) {
        this.allow = allow;
    }

    @Override
    public boolean isOwnedBy(String merchantId, String ownerId) {
        return allow && merchantId != null && !merchantId.isBlank()
                && ownerId != null && !ownerId.isBlank();
    }
}
