package com.aionn.identity.application.dto.legal.command;

import com.aionn.identity.domain.valueobject.LegalDocumentType;
import com.aionn.sharedkernel.application.command.Command;

import java.util.List;

public final class LegalDocumentCommands {

    private LegalDocumentCommands() {
    }

    public record Update(
            LegalDocumentType type,
            String locale,
            String title,
            String intro,
            List<Section> sections) implements Command {

        public record Section(String title, String body) {
        }
    }
}
