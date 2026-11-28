package com.aionn.identity.infrastructure.persistence.mapper;

import com.aionn.identity.domain.model.AuthSession;
import com.aionn.identity.infrastructure.persistence.entity.AuthSessionEntity;
import com.aionn.identity.infrastructure.persistence.entity.UserEntity;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

import java.time.Clock;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

class AuthSessionDomainMapperTest {

    private final AuthSessionDomainMapper mapper = Mappers.getMapper(AuthSessionDomainMapper.class);

    @Test
    void toEntityDoesNotCopyUserVersionIntoSession() {
        UserEntity user = UserEntity.builder()
                .userId("user-1")
                .version(42L)
                .build();
        AuthSession session = AuthSession.createNew(
                "session-1", "user-1", "127.0.0.1", "agent",
                Instant.now().plusSeconds(3600), Clock.systemUTC());

        AuthSessionEntity entity = mapper.toEntity(session, user);

        assertThat(entity.getSessionId()).isEqualTo("session-1");
        assertThat(entity.getUser()).isSameAs(user);
        // @Version belongs to the session row; copying the user's version also
        // forces lazy initialization of the associated user proxy.
        assertThat(entity.getVersion()).isZero();
    }
}
