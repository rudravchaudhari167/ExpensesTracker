package com.rudra.expense_tracker.dto.ai;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * Request payload for the AI Financial Assistant chatbot.
 * Financial data is NEVER accepted from the client; it is fetched strictly server-side.
 */
public record AiChatRequest(
        @NotBlank(message = "Message must not be blank")
        @Size(max = 1000, message = "Message must be at most 1000 characters")
        String message,

        @Size(max = 10)
        String currency,

        @Size(max = 100)
        String sessionId,

        @Size(max = 12, message = "Conversation history is limited to 12 recent messages")
        List<@Valid AiChatTurn> history
) {
}
