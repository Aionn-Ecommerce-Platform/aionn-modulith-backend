package com.aionn.identity.infrastructure.persistence.adapter.feedback;

import com.aionn.identity.application.policy.AdminValidationConstants;

import com.aionn.identity.application.dto.common.PageResult;
import com.aionn.identity.application.port.out.feedback.FeedbackPersistencePort;
import com.aionn.identity.domain.model.Feedback;
import com.aionn.identity.domain.valueobject.FeedbackCategory;
import com.aionn.identity.domain.valueobject.FeedbackStatus;
import com.aionn.identity.infrastructure.persistence.mapper.FeedbackDomainMapper;
import com.aionn.identity.infrastructure.persistence.repository.feedback.UserFeedbackRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

@Component
@RequiredArgsConstructor
public class FeedbackPersistenceAdapter implements FeedbackPersistencePort {

    private final UserFeedbackRepository repository;
    private final FeedbackDomainMapper feedbackDomainMapper;

    @Override
    public Feedback save(Feedback feedback) {
        return feedbackDomainMapper.toDomain(repository.save(feedbackDomainMapper.toEntity(feedback)));
    }

    @Override
    public Optional<Feedback> findById(String feedbackId) {
        return repository.findById(feedbackId).map(feedbackDomainMapper::toDomain);
    }

    @Override
    public List<Feedback> findByUserId(String userId) {
        return repository.findByUserIdOrderByCreatedAtDesc(userId).stream()
                .map(feedbackDomainMapper::toDomain)
                .toList();
    }

    @Override
    public PageResult<Feedback> findAdminPage(FeedbackStatus status, FeedbackCategory category,
            String search, java.time.Instant from, java.time.Instant to, int page, int size) {
        int safeSize = Math.clamp(size, 1, AdminValidationConstants.ADMIN_PAGE_MAX_SIZE);
        int safePage = Math.max(0, page);
        PageRequest pageRequest = PageRequest.of(safePage, safeSize);
        String searchPattern = search == null
                ? null
                : "%" + search.trim().toLowerCase(Locale.ROOT) + "%";
        var result = (from == null && to == null)
                ? repository.findAdminPage(status, category, searchPattern, pageRequest)
                : repository.findAdminPage(status, category,
                        from == null ? java.time.Instant.EPOCH : from,
                        to == null ? java.time.Instant.parse("9999-12-31T23:59:59Z") : to,
                        searchPattern, pageRequest);
        return new PageResult<>(
                result.getContent().stream().map(feedbackDomainMapper::toDomain).toList(),
                result.getNumber(),
                result.getSize(),
                result.getTotalElements());
    }

    @Override
    public PageResult<Feedback> findAdminPage(FeedbackStatus status, FeedbackCategory category,
            String search, int page, int size) {
        return findAdminPage(status, category, search, null, null, page, size);
    }
}
