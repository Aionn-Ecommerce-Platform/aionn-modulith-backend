package com.aionn.identity.application.usecase.auth;

import com.aionn.identity.application.dto.auth.result.SocialLinkResult;
import com.aionn.identity.application.mapper.AuthResultMapper;
import com.aionn.identity.application.port.in.auth.GetSocialLinksQueryPort;
import com.aionn.identity.application.service.AuthService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class GetSocialLinksUseCase implements GetSocialLinksQueryPort {

    private final AuthService authService;
    private final AuthResultMapper authResultMapper;

    @Override
    @Transactional(readOnly = true)
    public List<SocialLinkResult> execute(String userId) {
        return authService.listSocialLinks(userId).stream()
                .map(authResultMapper::toSocialLinkResult)
                .toList();
    }
}
