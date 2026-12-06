package com.rudra.expense_tracker.dto.ai;

import java.util.List;

/**
 * Response payload from the AI Financial Assistant chatbot.
 */
public record AiChatResponse(
        String reply,
        boolean aiPowered,
        String aiStatus,
        List<String> suggestedFollowUps,
        String timestamp
) {
}
