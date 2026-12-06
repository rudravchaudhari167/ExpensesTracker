package com.rudra.expense_tracker.service;

import com.rudra.expense_tracker.entity.AllowanceCycle;
import com.rudra.expense_tracker.entity.Transaction;
import com.rudra.expense_tracker.entity.TransactionType;
import com.rudra.expense_tracker.repository.AllowanceCycleRepository;
import com.rudra.expense_tracker.repository.TransactionRepository;
import com.rudra.expense_tracker.service.AiFinancialAnalyticsService.FinancialSnapshot;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

@ExtendWith(MockitoExtension.class)
class AiFinancialAnalyticsServiceTest {

    @Mock
    private TransactionRepository transactionRepository;

    @Mock
    private AllowanceCycleRepository allowanceCycleRepository;

    private FinancialDataScopeService scopeService;
    private AiFinancialAnalyticsService analyticsService;

    @BeforeEach
    void setUp() {
        scopeService = new FinancialDataScopeService(transactionRepository, allowanceCycleRepository);
        analyticsService = new AiFinancialAnalyticsService(scopeService);
    }

    @Test
    @DisplayName("analyze() handles empty transaction list safely")
    void testAnalyze_Empty() {
        FinancialSnapshot snapshot = analyticsService.analyze(List.of(), Optional.empty(), "INR");

        assertFalse(snapshot.hasData());
        assertEquals("INR", snapshot.currency());
        assertEquals(0, snapshot.totalTransactions());
        assertEquals(new BigDecimal("0.00"), snapshot.totalIncome());
        assertEquals(new BigDecimal("0.00"), snapshot.totalExpenses());
        assertNull(snapshot.biggestCategory());
        assertTrue(snapshot.topCategories().isEmpty());
        assertTrue(snapshot.budgetRecommendations().isEmpty());
    }

    @Test
    @DisplayName("analyze() computes category totals, MoM comparison, unnecessary expenses, and anomalies")
    void testAnalyze_RichDataset() {
        LocalDate curr = LocalDate.of(2026, 12, 5);
        LocalDate prev = LocalDate.of(2026, 11, 10);

        List<Transaction> txs = List.of(
                new Transaction(1L, "Monthly Stipend", new BigDecimal("25000.00"), TransactionType.INCOME, "Salary", curr.minusDays(2)),
                new Transaction(2L, "Monthly Stipend", new BigDecimal("25000.00"), TransactionType.INCOME, "Salary", prev),
                new Transaction(3L, "Matcha Latte", new BigDecimal("250.00"), TransactionType.EXPENSE, "Coffee", curr),
                new Transaction(4L, "Matcha Latte", new BigDecimal("250.00"), TransactionType.EXPENSE, "Coffee", curr.minusDays(1)),
                new Transaction(5L, "Matcha Latte", new BigDecimal("250.00"), TransactionType.EXPENSE, "Coffee", prev),
                new Transaction(6L, "Zomato Dinner", new BigDecimal("1800.00"), TransactionType.EXPENSE, "Food & Dining", curr),
                new Transaction(7L, "Zomato Dinner", new BigDecimal("600.00"), TransactionType.EXPENSE, "Food & Dining", prev),
                new Transaction(8L, "Hostel Rent", new BigDecimal("6000.00"), TransactionType.EXPENSE, "Housing & Rent", curr),
                new Transaction(9L, "Hostel Rent", new BigDecimal("6000.00"), TransactionType.EXPENSE, "Housing & Rent", prev),
                new Transaction(10L, "Groceries", new BigDecimal("1500.00"), TransactionType.EXPENSE, "Groceries", curr),
                new Transaction(11L, "Movie Night", new BigDecimal("500.00"), TransactionType.EXPENSE, "Entertainment", curr),
                new Transaction(12L, "Sneakers", new BigDecimal("2200.00"), TransactionType.EXPENSE, "Shopping", curr)
        );

        AllowanceCycle cycle = new AllowanceCycle("Dec Survival", new BigDecimal("15000.00"), curr.withDayOfMonth(1), curr.withDayOfMonth(28));
        cycle.setId(99L);

        FinancialSnapshot snapshot = analyticsService.analyze(txs, Optional.of(cycle), "INR");

        assertTrue(snapshot.hasData());
        assertEquals(new BigDecimal("50000.00"), snapshot.totalIncome());
        assertEquals(new BigDecimal("19350.00"), snapshot.totalExpenses());
        assertEquals(new BigDecimal("30650.00"), snapshot.netBalance());
        assertEquals(61.3, snapshot.savingsRatePercent());

        // Biggest category must be Housing & Rent (12000.00)
        assertNotNull(snapshot.biggestCategory());
        assertEquals("Housing & Rent", snapshot.biggestCategory().category());
        assertEquals(new BigDecimal("12000.00"), snapshot.biggestCategory().totalAmount());

        // Top 5 categories capped at 5
        assertEquals(5, snapshot.topCategories().size());

        // Month-over-month comparison: Dec 2026 (12500) vs Nov 2026 (6850)
        assertEquals("December 2026", snapshot.monthlyComparison().currentMonthLabel());
        assertEquals("November 2026", snapshot.monthlyComparison().previousMonthLabel());
        assertEquals(new BigDecimal("12500.00"), snapshot.monthlyComparison().currentMonthExpense());
        assertEquals(new BigDecimal("6850.00"), snapshot.monthlyComparison().previousMonthExpense());
        assertEquals("INCREASED", snapshot.monthlyComparison().trendDirection());

        // Repeated Coffee & Food & Dining flagged as unnecessary/discretionary
        assertFalse(snapshot.unnecessaryExpenses().isEmpty());
        assertTrue(snapshot.unnecessaryExpenses().stream()
                .anyMatch(u -> u.title().contains("Matcha Latte")));

        // Food & Dining jumped from 600 to 1800 (+200%) -> Anomaly alert
        assertTrue(snapshot.anomalyAlerts().stream()
                .anyMatch(a -> a.category().equals("Food & Dining")));

        // Smart budget recommendations populated
        assertFalse(snapshot.budgetRecommendations().isEmpty());
        assertTrue(snapshot.estimatedMonthlySavingsPotential().compareTo(BigDecimal.ZERO) > 0);

        // Prompt sanitization: DB IDs must not appear as "id=" in prompt context
        assertFalse(snapshot.sanitizedPromptContext().contains("id="));
        assertTrue(snapshot.sanitizedPromptContext().contains("Housing & Rent"));
    }

    @Test
    @DisplayName("buildDeterministicChatReply() answers category, comparison, and savings queries accurately")
    void testDeterministicChatReplies() {
        LocalDate curr = LocalDate.of(2026, 12, 5);
        LocalDate prev = LocalDate.of(2026, 11, 5);
        List<Transaction> txs = List.of(
                new Transaction("Salary", new BigDecimal("20000"), TransactionType.INCOME, "Salary", curr),
                new Transaction("Lunch", new BigDecimal("1200"), TransactionType.EXPENSE, "Food & Dining", curr),
                new Transaction("Lunch", new BigDecimal("800"), TransactionType.EXPENSE, "Food & Dining", prev),
                new Transaction("Latte", new BigDecimal("300"), TransactionType.EXPENSE, "Coffee", curr),
                new Transaction("Latte", new BigDecimal("300"), TransactionType.EXPENSE, "Coffee", curr.minusDays(1))
        );

        FinancialSnapshot snapshot = analyticsService.analyze(txs, Optional.empty(), "INR");

        String helloReply = analyticsService.buildDeterministicChatReply(snapshot, "hello");
        assertTrue(helloReply.contains("Hello!"));
        assertTrue(helloReply.contains("20000.00"));

        String foodReply = analyticsService.buildDeterministicChatReply(snapshot, "How much did I spend on food this month?");
        assertTrue(foodReply.contains("1200.00"));
        assertTrue(foodReply.contains("Food & Dining"));

        String compareReply = analyticsService.buildDeterministicChatReply(snapshot, "Compare my spending this month with last month");
        assertTrue(compareReply.contains("1800.00"));
        assertTrue(compareReply.contains("800.00"));

        String wasteReply = analyticsService.buildDeterministicChatReply(snapshot, "Where am I wasting the most money?");
        assertTrue(wasteReply.contains("Latte") || wasteReply.contains("Food & Dining"));
    }
}
