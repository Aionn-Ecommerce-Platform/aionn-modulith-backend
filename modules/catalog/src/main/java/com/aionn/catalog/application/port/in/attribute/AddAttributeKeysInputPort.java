package com.aionn.catalog.application.port.in.attribute;

import com.aionn.catalog.application.dto.attribute.command.AddAttributeKeysCommand;
import com.aionn.catalog.application.dto.attribute.result.AttributeTemplateResult;

public interface AddAttributeKeysInputPort {

    AttributeTemplateResult execute(AddAttributeKeysCommand command);
}
