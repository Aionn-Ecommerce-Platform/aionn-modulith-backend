package com.aionn.identity.infrastructure.policy;

import com.aionn.identity.domain.valueobject.KycProvider;
import com.aionn.identity.infrastructure.config.properties.KycProperties;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SpringKycPolicyTest {

    @Test
    void reflectsShuftiProvider() {
        SpringKycPolicy policy = new SpringKycPolicy(new KycProperties(KycProvider.SHUFTI, null));

        assertThat(policy.isShuftiEnabled()).isTrue();
        assertThat(policy.usesManagedProvider()).isTrue();
    }
}
