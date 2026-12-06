package com.rudra.expense_tracker.dto.ai;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Single conversation turn for bounded contextual AI chat.
 */
public record AiChatTurn(
        @NotBlank @Size(max = 20) String role,
        @NotBlank @Size(max = 2000) String content
) {
}
