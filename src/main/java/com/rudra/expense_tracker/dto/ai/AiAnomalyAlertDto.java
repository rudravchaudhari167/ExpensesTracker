package com.rudra.expense_tracker.dto.ai;

import java.math.BigDecimal;

/**
 * Alert for unusual spending spikes or outlier transactions.
 */
public record AiAnomalyAlertDto(
        String category,
        String title,
        String severity,
        String message,
        BigDecimal amount,
        Double spikePercent
) {
}
