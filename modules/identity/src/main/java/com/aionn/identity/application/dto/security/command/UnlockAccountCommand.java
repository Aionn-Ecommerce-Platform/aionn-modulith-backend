package com.aionn.identity.application.dto.security.command;

import com.aionn.sharedkernel.application.command.Command;

public record UnlockAccountCommand(
                String adminId,
                String userId) implements Command {
}
