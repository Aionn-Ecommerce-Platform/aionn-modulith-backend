package com.aionn.catalog.application.usecase.attribute;

import com.aionn.catalog.application.dto.attribute.command.UpdateAttributeTranslationsCommand;
import com.aionn.catalog.application.dto.attribute.result.AttributeTemplateResult;
import com.aionn.catalog.application.mapper.AttributeTemplateResultMapper;
import com.aionn.catalog.application.port.in.attribute.UpdateAttributeTranslationsInputPort;
import com.aionn.catalog.application.service.AttributeTemplateService;
import com.aionn.catalog.domain.model.AttributeTemplate;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class UpdateAttributeTranslationsUseCase implements UpdateAttributeTranslationsInputPort {

    private final AttributeTemplateService attributeTemplateService;
    private final AttributeTemplateResultMapper mapper;

    @Override
    @Transactional
    public AttributeTemplateResult execute(UpdateAttributeTranslationsCommand command) {
        AttributeTemplate template = attributeTemplateService.updateTranslations(command);
        return mapper.toResult(template);
    }
}
