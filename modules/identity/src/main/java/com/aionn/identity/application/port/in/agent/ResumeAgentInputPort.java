package com.aionn.identity.application.port.in.agent;

import com.aionn.identity.application.dto.agent.command.ResumeAgentCommand;
import com.aionn.identity.application.dto.agent.result.AgentIdentityResult;

public interface ResumeAgentInputPort {
    AgentIdentityResult execute(ResumeAgentCommand command);
}
