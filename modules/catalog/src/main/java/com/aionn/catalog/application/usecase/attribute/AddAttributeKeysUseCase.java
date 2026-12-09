package com.aionn.catalog.application.usecase.attribute;

import com.aionn.catalog.application.dto.attribute.command.AddAttributeKeysCommand;
import com.aionn.catalog.application.dto.attribute.result.AttributeTemplateResult;
import com.aionn.catalog.application.mapper.AttributeTemplateResultMapper;
import com.aionn.catalog.application.port.in.attribute.AddAttributeKeysInputPort;
import com.aionn.catalog.application.service.AttributeTemplateService;
import com.aionn.catalog.domain.model.AttributeTemplate;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional
public class AddAttributeKeysUseCase implements AddAttributeKeysInputPort {

    private final AttributeTemplateService attributeTemplateService;
    private final AttributeTemplateResultMapper mapper;

    @Override
    public AttributeTemplateResult execute(AddAttributeKeysCommand command) {
        AttributeTemplate template = attributeTemplateService.addAttributes(command);
        return mapper.toResult(template);
    }
}
