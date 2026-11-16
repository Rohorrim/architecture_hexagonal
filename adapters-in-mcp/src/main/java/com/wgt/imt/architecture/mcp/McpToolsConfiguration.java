package com.wgt.imt.architecture.mcp;

import com.wgt.imt.architecture.mcp.tools.ToolHandler;
import com.wgt.imt.architecture.mcp.prompts.clients.AnalyseClientPromptHandler;
import io.modelcontextprotocol.server.McpServerFeatures.SyncPromptSpecification;
import io.modelcontextprotocol.spec.McpSchema;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.ai.tool.method.MethodToolCallbackProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** Registers the adapter methods annotated with Spring AI {@code @Tool} as MCP tools. */
@Configuration
public class McpToolsConfiguration {

    @Bean
    ToolCallbackProvider mcpToolCallbackProvider(final Collection<ToolHandler<?>> toolHandlers) {
        return MethodToolCallbackProvider.builder()
                .toolObjects(toolHandlers.toArray())
                .build();
    }

    @Bean
    List<SyncPromptSpecification> promptSpecifications(final AnalyseClientPromptHandler promptHandler) {
        // Spring AI (McpServerAutoConfiguration) n'injecte que les beans de type List<SyncPromptSpecification> :
        // un bean SyncPromptSpecification isolé serait silencieusement ignoré (prompts/list renverrait []).
        var prompt = new McpSchema.Prompt(
                promptHandler.getName(),
                promptHandler.getPromptDescription(),
                promptHandler.getArguments().stream()
                        .map(argument -> new McpSchema.PromptArgument(
                                argument.name(), argument.description(), argument.required()))
                        .toList());

        return List.of(new SyncPromptSpecification(prompt, (exchange, request) -> {
            Map<String, String> arguments = request.arguments() == null
                    ? Map.of()
                    : request.arguments().entrySet().stream().collect(Collectors.toMap(
                            Map.Entry::getKey,
                            entry -> String.valueOf(entry.getValue())));
            var renderedPrompt = promptHandler.apply(arguments);
            var messages = renderedPrompt.messages().stream()
                    .map(message -> new McpSchema.PromptMessage(
                            McpSchema.Role.valueOf(message.role().toUpperCase()),
                            new McpSchema.TextContent(message.content())))
                    .toList();
            return new McpSchema.GetPromptResult(promptHandler.getPromptDescription(), messages);
        }));
    }
}
