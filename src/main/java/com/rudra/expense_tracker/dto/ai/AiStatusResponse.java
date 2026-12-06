package com.rudra.expense_tracker.dto.ai;

/**
 * Status response indicating whether a Spring AI LLM API key is configured.
 */
public record AiStatusResponse(
        boolean configured,
        String provider,
        String model
) {
}
