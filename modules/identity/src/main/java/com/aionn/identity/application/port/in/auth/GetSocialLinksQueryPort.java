package com.aionn.identity.application.port.in.auth;

import com.aionn.identity.application.dto.auth.result.SocialLinkResult;

import java.util.List;

public interface GetSocialLinksQueryPort {
    List<SocialLinkResult> execute(String userId);
}
