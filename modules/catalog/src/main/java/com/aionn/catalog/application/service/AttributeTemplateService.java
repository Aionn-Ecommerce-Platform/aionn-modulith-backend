package com.aionn.catalog.application.service;

import com.aionn.catalog.application.dto.attribute.command.ConfigureFilterableCommand;
import com.aionn.catalog.application.dto.attribute.command.AddAttributeKeysCommand;
import com.aionn.catalog.application.dto.attribute.command.CreateAttributeTemplateCommand;
import com.aionn.catalog.application.dto.attribute.command.UpdateAttributeTranslationsCommand;
import com.aionn.catalog.application.port.out.attribute.AttributeTemplatePersistencePort;
import com.aionn.catalog.application.port.out.category.CategoryPersistencePort;
import com.aionn.catalog.domain.exception.CatalogErrorCode;
import com.aionn.catalog.domain.exception.CatalogException;
import com.aionn.catalog.domain.model.AttributeTemplate;
import com.aionn.sharedkernel.application.port.EventPublisher;
import com.aionn.sharedkernel.util.IdGenerator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;

@Slf4j
@Service
@Transactional
@RequiredArgsConstructor
public class AttributeTemplateService {

    private final AttributeTemplatePersistencePort attributeTemplatePersistencePort;
    private final CategoryPersistencePort categoryPersistencePort;
    private final EventPublisher eventPublisher;
    private final Clock clock;

    public AttributeTemplate create(CreateAttributeTemplateCommand command) {
        categoryPersistencePort.findById(command.categoryId())
                .orElseThrow(() -> new CatalogException(CatalogErrorCode.CATEGORY_NOT_FOUND));
        if (attributeTemplatePersistencePort.findByCategoryId(command.categoryId()).isPresent()) {
            throw new CatalogException(CatalogErrorCode.INVALID_ARGUMENT,
                    "Attribute template already exists for this category");
        }
        AttributeTemplate template = AttributeTemplate.create(IdGenerator.ulid(),
                command.categoryId(), command.attributeKeys(), command.translations(), clock);
        AttributeTemplate saved = attributeTemplatePersistencePort.save(template);
        eventPublisher.publish(template.pullEvents());
        return saved;
    }

    public AttributeTemplate addAttributes(AddAttributeKeysCommand command) {
        AttributeTemplate template = attributeTemplatePersistencePort.findById(command.templateId())
                .orElseThrow(() -> new CatalogException(CatalogErrorCode.ATTRIBUTE_TEMPLATE_NOT_FOUND));
        template.addAttributes(command.attributeKeys(), command.translations(), clock);
        AttributeTemplate saved = attributeTemplatePersistencePort.save(template);
        eventPublisher.publish(template.pullEvents());
        return saved;
    }

    public AttributeTemplate configureFilterable(ConfigureFilterableCommand command) {        AttributeTemplate template = attributeTemplatePersistencePort.findById(command.templateId())
                .orElseThrow(() -> new CatalogException(CatalogErrorCode.ATTRIBUTE_TEMPLATE_NOT_FOUND));
        template.configureFilterable(command.attributeKey(), command.filterable(), clock);
        AttributeTemplate saved = attributeTemplatePersistencePort.save(template);
        eventPublisher.publish(template.pullEvents());
        return saved;
    }

    public AttributeTemplate updateTranslations(UpdateAttributeTranslationsCommand command) {
        AttributeTemplate template = attributeTemplatePersistencePort.findById(command.templateId())
                .orElseThrow(() -> new CatalogException(CatalogErrorCode.ATTRIBUTE_TEMPLATE_NOT_FOUND));
        template.updateTranslations(command.translations(), clock);
        AttributeTemplate saved = attributeTemplatePersistencePort.save(template);
        eventPublisher.publish(template.pullEvents());
        return saved;
    }

    @Transactional(readOnly = true)
    public AttributeTemplate get(String templateId) {
        return attributeTemplatePersistencePort.findById(templateId)
                .orElseThrow(() -> new CatalogException(CatalogErrorCode.ATTRIBUTE_TEMPLATE_NOT_FOUND));
    }

    @Transactional(readOnly = true)
    public AttributeTemplate getByCategory(String categoryId) {
        return attributeTemplatePersistencePort.findByCategoryId(categoryId)
                .orElseThrow(() -> new CatalogException(CatalogErrorCode.ATTRIBUTE_TEMPLATE_NOT_FOUND));
    }
}
