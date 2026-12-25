package io.github.akjkhatri.paymenttriage.agent;

import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;
import org.springframework.ai.tool.metadata.ToolMetadata;

/** Records a tool call and then runs it. If the call cannot be recorded, it does not run. */
record LoggedToolCallback(ToolCallback tool, ToolCallLog log) implements ToolCallback {

    @Override
    public ToolDefinition getToolDefinition() {
        return tool.getToolDefinition();
    }

    @Override
    public ToolMetadata getToolMetadata() {
        return tool.getToolMetadata();
    }

    @Override
    public String call(String arguments) {
        throw new IllegalStateException("A tool call needs to know which question it belongs to");
    }

    @Override
    public String call(String arguments, ToolContext context) {
        TriageSession session = TriageSession.from(context);
        log.record(session, getToolDefinition().name(), arguments);
        session.toolCalled(arguments);
        return tool.call(arguments, context);
    }
}
