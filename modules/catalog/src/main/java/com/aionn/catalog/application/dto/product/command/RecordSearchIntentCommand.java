package com.aionn.catalog.application.dto.product.command;

import java.util.List;





public record RecordSearchIntentCommand(
        String userId,
        String keyword,
        List<String> categoryIds,
        List<String> brandIds) {
}
