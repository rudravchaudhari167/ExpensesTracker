package com.rudra.expense_tracker.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.model.chat.client.autoconfigure.ChatClientAutoConfiguration;
import org.springframework.ai.model.openai.autoconfigure.OpenAiChatAutoConfiguration;
import org.springframework.ai.model.tool.autoconfigure.ToolCallingAutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

class SpringAiAutoConfigTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(
                    ToolCallingAutoConfiguration.class,
                    OpenAiChatAutoConfiguration.class,
                    ChatClientAutoConfiguration.class
            ));

    @Test
    @DisplayName("Spring AI OpenAI ChatModel & ChatClient.Builder boot cleanly with fallback placeholder key")
    void testSpringAiAutoConfigurationBootsCleanly() {
        contextRunner
                .withPropertyValues(
                        "spring.ai.openai.api-key=not-configured",
                        "spring.ai.openai.base-url=https://api.openai.com",
                        "spring.ai.openai.chat.model=gpt-4o-mini",
                        "spring.ai.openai.chat.temperature=0.3"
                )
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(ChatModel.class);
                    assertThat(context).hasSingleBean(ChatClient.Builder.class);
                });
    }
}
