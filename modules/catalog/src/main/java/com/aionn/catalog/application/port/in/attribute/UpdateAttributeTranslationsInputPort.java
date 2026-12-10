package com.aionn.catalog.application.port.in.attribute;

import com.aionn.catalog.application.dto.attribute.command.UpdateAttributeTranslationsCommand;
import com.aionn.catalog.application.dto.attribute.result.AttributeTemplateResult;

public interface UpdateAttributeTranslationsInputPort {

    AttributeTemplateResult execute(UpdateAttributeTranslationsCommand command);
}
