package com.rudra.expense_tracker.dto.ai;

import java.math.BigDecimal;

/**
 * Monthly trend data point for AI Dashboard visualization.
 */
public record AiMonthlyTrendPointDto(
        String monthKey,
        String label,
        BigDecimal income,
        BigDecimal expense,
        BigDecimal netSavings
) {
}
