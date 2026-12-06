package com.rudra.expense_tracker.dto.ai;

import java.math.BigDecimal;

/**
 * Aggregated category spending statistics computed deterministically in the backend.
 */
public record AiCategoryStatDto(
        String category,
        BigDecimal totalAmount,
        double percentage,
        int transactionCount,
        BigDecimal currentMonthAmount,
        BigDecimal previousMonthAmount,
        Double monthOverMonthChangePercent
) {
}
