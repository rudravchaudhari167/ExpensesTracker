package com.rudra.expense_tracker.dto.ai;

import java.math.BigDecimal;

/**
 * Identified potential unnecessary, impulsive, or frequent discretionary expense pattern.
 */
public record AiUnnecessaryExpenseDto(
        String title,
        String category,
        BigDecimal totalAmount,
        int frequency,
        String reason,
        BigDecimal potentialMonthlySavings
) {
}
