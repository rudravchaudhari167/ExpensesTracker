package com.rudra.expense_tracker.dto.ai;

import java.math.BigDecimal;

/**
 * Smart category budget recommendation derived from historical spending patterns.
 */
public record AiBudgetRecommendationDto(
        String category,
        BigDecimal currentMonthlySpend,
        BigDecimal averageMonthlySpend,
        BigDecimal recommendedMonthlyBudget,
        BigDecimal potentialSavings,
        String priority,
        String status,
        String rationale
) {
}
