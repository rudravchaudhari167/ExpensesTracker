package com.rudra.expense_tracker.service;

import com.rudra.expense_tracker.entity.AllowanceCycle;
import com.rudra.expense_tracker.entity.Transaction;
import com.rudra.expense_tracker.repository.AllowanceCycleRepository;
import com.rudra.expense_tracker.repository.TransactionRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.Principal;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;

/**
 * Resolves the server-side financial data scope for the current caller and enforces
 * strict data minimization before any transaction context is passed to Spring AI.
 */
@Service
public class FinancialDataScopeService {

    private final TransactionRepository transactionRepository;
    private final AllowanceCycleRepository allowanceCycleRepository;

    public FinancialDataScopeService(
            TransactionRepository transactionRepository,
            AllowanceCycleRepository allowanceCycleRepository) {
        this.transactionRepository = transactionRepository;
        this.allowanceCycleRepository = allowanceCycleRepository;
    }

    /**
     * Resolves a stable scope key from the server-verified Principal when present,
     * falling back to the single-user local ledger scope when no auth principal exists.
     */
    public String resolveScopeKey(Principal principal) {
        if (principal != null && principal.getName() != null && !principal.getName().isBlank()) {
            return "user:" + principal.getName().trim();
        }
        return "local-workspace";
    }

    /**
     * Loads transactions strictly from the backend repository (never from client payloads),
     * sorted newest-first by date then ID.
     */
    @Transactional(readOnly = true)
    public List<Transaction> loadScopedTransactions(Principal principal) {
        // Note: Existing schema is single-user without a users table; when Principal-based
        // multi-user auth is added to Transaction, filter strictly by resolveScopeKey(principal).
        List<Transaction> all = transactionRepository.findAll();
        if (all == null || all.isEmpty()) {
            return List.of();
        }
        return all.stream()
                .filter(tx -> tx != null && tx.getAmount() != null)
                .sorted(Comparator
                        .comparing((Transaction tx) -> tx.getDate(), Comparator.nullsLast(Comparator.reverseOrder()))
                        .thenComparing((Transaction tx) -> tx.getId(), Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();
    }

    /**
     * Loads the active student survival allowance cycle if configured.
     */
    @Transactional(readOnly = true)
    public Optional<AllowanceCycle> loadActiveAllowanceCycle() {
        return allowanceCycleRepository.findFirstByActiveTrueOrderByStartDateDesc();
    }

    /**
     * Sanitizes free-text labels (titles/categories) before embedding in LLM prompts.
     */
    public String sanitizeLabel(String raw, int maxLen) {
        if (raw == null || raw.isBlank()) {
            return "General";
        }
        String cleaned = raw.replaceAll("[\\p{Cntrl}\\r\\n\\t]+", " ").trim();
        if (cleaned.length() > maxLen) {
            return cleaned.substring(0, maxLen).trim();
        }
        return cleaned;
    }

    /**
     * Computes a deterministic fingerprint of the current financial dataset so AI insights
     * automatically refresh whenever transactions change.
     */
    public String computeDataFingerprint(List<Transaction> transactions, Optional<AllowanceCycle> activeCycle) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            StringBuilder sb = new StringBuilder();
            for (Transaction tx : transactions) {
                sb.append(tx.getId()).append('|')
                        .append(tx.getType()).append('|')
                        .append(tx.getCategory()).append('|')
                        .append(tx.getAmount()).append('|')
                        .append(tx.getDate()).append('|')
                        .append(tx.getTitle()).append(';');
            }
            activeCycle.ifPresent(cycle -> sb.append("cycle:")
                    .append(cycle.getId()).append('|')
                    .append(cycle.getAllowanceAmount()).append('|')
                    .append(cycle.getFixedExpenses()).append('|')
                    .append(cycle.getEmergencyReserve()));
            byte[] hash = digest.digest(sb.toString().getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash).substring(0, 16);
        } catch (Exception ex) {
            return String.valueOf(transactions.size());
        }
    }
}
