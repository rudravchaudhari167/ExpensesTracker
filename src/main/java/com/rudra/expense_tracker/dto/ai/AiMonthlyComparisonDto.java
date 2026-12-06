package com.rudra.expense_tracker.dto.ai;

import java.math.BigDecimal;

/**
 * Month-over-month spending and income comparison.
 */
public record AiMonthlyComparisonDto(
        String currentMonthLabel,
        String previousMonthLabel,
        BigDecimal currentMonthExpense,
        BigDecimal previousMonthExpense,
        BigDecimal currentMonthIncome,
        BigDecimal previousMonthIncome,
        Double expenseChangePercent,
        String trendDirection
) {
}
