package com.rudra.expense_tracker.service;

import com.rudra.expense_tracker.dto.ai.*;
import com.rudra.expense_tracker.entity.AllowanceCycle;
import com.rudra.expense_tracker.entity.Transaction;
import com.rudra.expense_tracker.entity.TransactionType;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.YearMonth;
import java.time.format.TextStyle;
import java.util.*;

/**
 * Deterministic backend financial analytics engine.
 * Performs all monetary math using BigDecimal so insights, comparisons, budgets,
 * and anomaly detection are mathematically accurate and never hallucinated by the LLM.
 */
@Service
public class AiFinancialAnalyticsService {

    private static final Set<String> DISCRETIONARY_KEYWORDS = Set.of(
            "coffee", "cafe", "latte", "tea", "snack", "snacks", "dining", "food",
            "restaurant", "takeout", "delivery", "zomato", "swiggy", "pizza",
            "entertainment", "movie", "movies", "netflix", "spotify", "subscription",
            "subscriptions", "shopping", "fashion", "clothes", "clothing", "gaming",
            "game", "party", "impulse", "lifestyle", "dessert", "drinks", "hobby"
    );

    private static final Set<String> ESSENTIAL_KEYWORDS = Set.of(
            "rent", "housing", "utilities", "electricity", "water", "internet", "broadband",
            "groceries", "grocery", "education", "tuition", "books", "college",
            "health", "medical", "medicine", "pharmacy", "insurance", "transport",
            "transportation", "bus", "metro", "fuel"
    );

    private final FinancialDataScopeService scopeService;

    public AiFinancialAnalyticsService(FinancialDataScopeService scopeService) {
        this.scopeService = scopeService;
    }

    /**
     * Builds a full deterministic snapshot of the user's financial state.
     */
    public FinancialSnapshot analyze(List<Transaction> transactions, Optional<AllowanceCycle> activeCycle, String currencyCode) {
        String normalizedCurrency = normalizeCurrency(currencyCode);
        String symbol = currencySymbol(normalizedCurrency);

        if (transactions == null || transactions.isEmpty()) {
            return FinancialSnapshot.empty(normalizedCurrency, symbol);
        }

        BigDecimal totalIncome = BigDecimal.ZERO;
        BigDecimal totalExpenses = BigDecimal.ZERO;
        List<Transaction> expenses = new ArrayList<>();
        List<Transaction> incomes = new ArrayList<>();

        for (Transaction tx : transactions) {
            if (tx == null || tx.getAmount() == null || tx.getType() == null) {
                continue;
            }
            BigDecimal amt = tx.getAmount().abs();
            if (tx.getType() == TransactionType.INCOME) {
                totalIncome = totalIncome.add(amt);
                incomes.add(tx);
            } else if (tx.getType() == TransactionType.EXPENSE) {
                totalExpenses = totalExpenses.add(amt);
                expenses.add(tx);
            }
        }

        totalIncome = scale(totalIncome);
        totalExpenses = scale(totalExpenses);
        BigDecimal netBalance = scale(totalIncome.subtract(totalExpenses));
        double savingsRate = computeSavingsRate(totalIncome, totalExpenses);

        YearMonth anchorMonth = resolveAnchorMonth(transactions);
        YearMonth previousMonth = anchorMonth.minusMonths(1);

        List<AiCategoryStatDto> allCategoryStats = computeCategoryStats(expenses, totalExpenses, anchorMonth, previousMonth);
        AiCategoryStatDto biggestCategory = allCategoryStats.isEmpty() ? null : allCategoryStats.get(0);
        List<AiCategoryStatDto> topCategories = allCategoryStats.stream().limit(5).toList();

        List<AiMonthlyTrendPointDto> monthlyTrend = computeMonthlyTrend(transactions, anchorMonth, 6);
        AiMonthlyComparisonDto monthlyComparison = computeMonthlyComparison(transactions, anchorMonth, previousMonth);

        List<AiUnnecessaryExpenseDto> unnecessaryExpenses = detectUnnecessaryExpenses(expenses, anchorMonth);
        List<AiAnomalyAlertDto> anomalyAlerts = detectAnomalies(expenses, allCategoryStats, anchorMonth, symbol);
        List<AiBudgetRecommendationDto> budgetRecommendations = computeBudgetRecommendations(
                expenses, allCategoryStats, totalIncome, anchorMonth, symbol
        );

        BigDecimal estimatedSavingsPotential = BigDecimal.ZERO;
        for (AiBudgetRecommendationDto rec : budgetRecommendations) {
            if (rec.potentialSavings() != null) {
                estimatedSavingsPotential = estimatedSavingsPotential.add(rec.potentialSavings());
            }
        }
        estimatedSavingsPotential = scale(estimatedSavingsPotential);
        if (estimatedSavingsPotential.compareTo(BigDecimal.ZERO) == 0 && !unnecessaryExpenses.isEmpty()) {
            BigDecimal leakSavings = BigDecimal.ZERO;
            for (AiUnnecessaryExpenseDto leak : unnecessaryExpenses) {
                if (leak.potentialMonthlySavings() != null) {
                    leakSavings = leakSavings.add(leak.potentialMonthlySavings());
                }
            }
            estimatedSavingsPotential = scale(leakSavings);
        }

        int healthScore = computeHealthScore(totalIncome, totalExpenses, savingsRate, allCategoryStats, anomalyAlerts);
        String healthScoreLabel = labelForHealthScore(healthScore);

        String promptContext = buildSanitizedPromptContext(
                normalizedCurrency, symbol, transactions.size(), totalIncome, totalExpenses, netBalance,
                savingsRate, healthScore, healthScoreLabel, anchorMonth, previousMonth,
                allCategoryStats, monthlyComparison, unnecessaryExpenses, anomalyAlerts,
                budgetRecommendations, estimatedSavingsPotential, expenses, activeCycle
        );

        return new FinancialSnapshot(
                true,
                normalizedCurrency,
                symbol,
                transactions.size(),
                totalIncome,
                totalExpenses,
                netBalance,
                savingsRate,
                healthScore,
                healthScoreLabel,
                biggestCategory,
                topCategories,
                allCategoryStats,
                monthlyTrend,
                monthlyComparison,
                unnecessaryExpenses,
                budgetRecommendations,
                anomalyAlerts,
                estimatedSavingsPotential,
                promptContext
        );
    }

    /**
     * Generates deterministic fallback insights when no external AI key is configured or an AI API call fails.
     */
    public AiStructuredInsightsDto buildDeterministicInsights(FinancialSnapshot snapshot) {
        if (!snapshot.hasData()) {
            return new AiStructuredInsightsDto(
                    "No transactions recorded yet. Add your income and expenses to unlock personalized AI financial insights.",
                    "Your ledger is currently empty. Once you log transactions, Spendl AI will map your spending habits and patterns.",
                    List.of(),
                    List.of(),
                    List.of("Record your regular income and daily expenses for at least 7 days to establish a baseline."),
                    List.of()
            );
        }

        String sym = snapshot.currencySymbol();
        AiCategoryStatDto top = snapshot.biggestCategory();
        AiMonthlyComparisonDto mom = snapshot.monthlyComparison();

        StringBuilder healthSummary = new StringBuilder();
        healthSummary.append("Your financial health score is ").append(snapshot.healthScore())
                .append("/100 (").append(snapshot.healthScoreLabel()).append("). ");
        if (snapshot.totalIncome().compareTo(BigDecimal.ZERO) > 0) {
            healthSummary.append("Across ").append(snapshot.totalTransactions())
                    .append(" transactions, you recorded ").append(fmt(sym, snapshot.totalIncome()))
                    .append(" in income and ").append(fmt(sym, snapshot.totalExpenses()))
                    .append(" in expenses, maintaining a ")
                    .append(formatDouble(snapshot.savingsRatePercent())).append("% savings rate.");
        } else {
            healthSummary.append("You have logged ").append(fmt(sym, snapshot.totalExpenses()))
                    .append(" in total expenses across ").append(snapshot.totalTransactions())
                    .append(" transactions. Log your income sources to unlock net savings rate tracking.");
        }

        StringBuilder behaviorSummary = new StringBuilder();
        if (top != null) {
            behaviorSummary.append(top.category()).append(" is your largest spending category at ")
                    .append(fmt(sym, top.totalAmount())).append(" (")
                    .append(formatDouble(top.percentage())).append("% of total spending across ")
                    .append(top.transactionCount()).append(" transactions). ");
        }
        if (mom != null && mom.expenseChangePercent() != null) {
            String dir = mom.expenseChangePercent() > 0 ? "increased by " : "decreased by ";
            behaviorSummary.append("In ").append(mom.currentMonthLabel()).append(", spending ")
                    .append(dir).append(formatDouble(Math.abs(mom.expenseChangePercent())))
                    .append("% compared to ").append(mom.previousMonthLabel()).append(".");
        } else if (mom != null) {
            behaviorSummary.append("Current period (" + mom.currentMonthLabel() + ") spending stands at ")
                    .append(fmt(sym, mom.currentMonthExpense())).append(".");
        }

        List<String> wastingHabits = new ArrayList<>();
        for (AiUnnecessaryExpenseDto item : snapshot.unnecessaryExpenses().stream().limit(3).toList()) {
            wastingHabits.add(item.title() + " (" + item.category() + "): "
                    + fmt(sym, item.totalAmount()) + " across " + item.frequency()
                    + " occurrence(s) — " + item.reason());
        }
        if (wastingHabits.isEmpty() && top != null && top.percentage() >= 40.0) {
            wastingHabits.add("High concentration in " + top.category() + " (" + formatDouble(top.percentage())
                    + "% of all outflows) creates budget vulnerability.");
        }

        List<String> reductions = new ArrayList<>();
        for (AiBudgetRecommendationDto rec : snapshot.budgetRecommendations().stream()
                .filter(r -> r.potentialSavings().compareTo(BigDecimal.ZERO) > 0)
                .limit(3)
                .toList()) {
            reductions.add("Trim " + rec.category() + " from " + fmt(sym, rec.currentMonthlySpend())
                    + " to " + fmt(sym, rec.recommendedMonthlyBudget())
                    + " to save " + fmt(sym, rec.potentialSavings()) + "/month.");
        }
        if (reductions.isEmpty() && top != null) {
            BigDecimal tenPct = scale(top.totalAmount().multiply(BigDecimal.valueOf(0.15)));
            reductions.add("A 15% reduction in " + top.category() + " would free up " + fmt(sym, tenPct) + ".");
        }

        List<String> tips = new ArrayList<>();
        if (snapshot.estimatedMonthlySavingsPotential().compareTo(BigDecimal.ZERO) > 0) {
            tips.add("Following the recommended category caps can save roughly "
                    + fmt(sym, snapshot.estimatedMonthlySavingsPotential()) + " per month.");
        }
        if (snapshot.savingsRatePercent() < 20.0 && snapshot.totalIncome().compareTo(BigDecimal.ZERO) > 0) {
            tips.add("Aim to automate at least 20% of your monthly income into savings before discretionary spending.");
        } else {
            tips.add("Keep discretionary categories (dining, coffee, impulse shopping) under 30% of monthly outflows.");
        }
        if (!snapshot.unnecessaryExpenses().isEmpty()) {
            tips.add("Batch or cap frequent small purchases like "
                    + snapshot.unnecessaryExpenses().get(0).title() + " using a weekly pocket allowance.");
        } else {
            tips.add("Review recurring categories weekly so minor spikes are caught before month-end.");
        }

        List<String> warnings = new ArrayList<>();
        for (AiAnomalyAlertDto alert : snapshot.anomalyAlerts().stream().limit(3).toList()) {
            warnings.add(alert.message());
        }
        if (snapshot.totalIncome().compareTo(BigDecimal.ZERO) > 0
                && snapshot.totalExpenses().compareTo(snapshot.totalIncome()) > 0) {
            warnings.add("Total expenses (" + fmt(sym, snapshot.totalExpenses())
                    + ") exceed total income (" + fmt(sym, snapshot.totalIncome()) + ").");
        }

        return new AiStructuredInsightsDto(
                healthSummary.toString().trim(),
                behaviorSummary.toString().trim(),
                wastingHabits,
                reductions,
                tips,
                warnings
        );
    }

    /**
     * Generates a grounded deterministic chat reply when live LLM is unavailable or unconfigured.
     */
    public String buildDeterministicChatReply(FinancialSnapshot snapshot, String userMessage) {
        if (!snapshot.hasData()) {
            return "You don't have any recorded transactions in your database yet. Add some expenses or income first, and I'll analyze your real spending patterns right away!";
        }

        String q = userMessage == null ? "" : userMessage.toLowerCase(Locale.ROOT).trim();
        String sym = snapshot.currencySymbol();
        AiCategoryStatDto top = snapshot.biggestCategory();
        AiMonthlyComparisonDto mom = snapshot.monthlyComparison();

        if (q.matches("^(hi|hello|hey|hola|namaste|good\\s+(morning|afternoon|evening))[!.,?\\s]*$")) {
            return String.format(
                    "Hello! 👋 Here's a quick look at your live finances: you've logged **%d transactions** with **%s** in income, **%s** in expenses, and a **%s** net balance (%.1f%% savings rate). %s\n\nAsk me things like:\n- Where am I wasting the most money?\n- Which category has the highest expenses?\n- How can I save %s2,000 next month?",
                    snapshot.totalTransactions(),
                    fmt(sym, snapshot.totalIncome()),
                    fmt(sym, snapshot.totalExpenses()),
                    fmt(sym, snapshot.netBalance()),
                    snapshot.savingsRatePercent(),
                    top != null ? "Your top spending area is **" + top.category() + "** (" + fmt(sym, top.totalAmount()) + ")." : "",
                    sym
            ).trim();
        }

        // Check if user asks about a specific category (e.g., food, coffee, shopping, groceries)
        for (AiCategoryStatDto cat : snapshot.allCategories()) {
            String catLower = cat.category().toLowerCase(Locale.ROOT);
            String firstWord = catLower.split("[\\s&/]+")[0];
            if ((!catLower.isBlank() && q.contains(catLower)) || (firstWord.length() >= 3 && q.contains(firstWord))) {
                return String.format(
                        "Based on your recorded transactions, you spent **%s** on **%s** in %s (and **%s** total across %d transactions, which is %.1f%% of your expenses). %s",
                        fmt(sym, cat.currentMonthAmount()),
                        cat.category(),
                        mom.currentMonthLabel(),
                        fmt(sym, cat.totalAmount()),
                        cat.transactionCount(),
                        cat.percentage(),
                        cat.previousMonthAmount().compareTo(BigDecimal.ZERO) > 0
                                ? "In " + mom.previousMonthLabel() + ", you spent " + fmt(sym, cat.previousMonthAmount()) + " in this category."
                                : ""
                ).trim();
            }
        }

        if (q.contains("compare") || q.contains("last month") || q.contains("previous month")) {
            String diffText = mom.expenseChangePercent() != null
                    ? String.format("That is a **%.1f%% %s** compared to %s.",
                    Math.abs(mom.expenseChangePercent()),
                    mom.expenseChangePercent() >= 0 ? "increase" : "decrease",
                    mom.previousMonthLabel())
                    : "There are no recorded expenses in " + mom.previousMonthLabel() + " to compute a percentage change.";
            return String.format(
                    "In **%s**, your expenses are **%s** (income: %s), compared to **%s** in **%s** (income: %s). %s",
                    mom.currentMonthLabel(),
                    fmt(sym, mom.currentMonthExpense()),
                    fmt(sym, mom.currentMonthIncome()),
                    fmt(sym, mom.previousMonthExpense()),
                    mom.previousMonthLabel(),
                    fmt(sym, mom.previousMonthIncome()),
                    diffText
            );
        }

        if (q.contains("wasting") || q.contains("unnecessary") || q.contains("excessive")) {
            if (!snapshot.unnecessaryExpenses().isEmpty()) {
                StringBuilder sb = new StringBuilder("Here are your biggest potential money-leaks based on your transaction history:\n");
                for (AiUnnecessaryExpenseDto u : snapshot.unnecessaryExpenses().stream().limit(3).toList()) {
                    sb.append("- **").append(u.title()).append("** (").append(u.category()).append("): ")
                            .append(fmt(sym, u.totalAmount())).append(" across ").append(u.frequency())
                            .append(" purchase(s) — ").append(u.reason()).append("\n");
                }
                sb.append("Trimming these could save about **").append(fmt(sym, snapshot.estimatedMonthlySavingsPotential())).append("/month**.");
                return sb.toString();
            }
            if (top != null) {
                return "No glaring micro-leaks were flagged, though **" + top.category() + "** takes up **"
                        + formatDouble(top.percentage()) + "%** (" + fmt(sym, top.totalAmount()) + ") of your total spending.";
            }
        }

        if (q.contains("save") || q.contains("budget") || q.contains("reduce")) {
            StringBuilder sb = new StringBuilder();
            if (!snapshot.budgetRecommendations().isEmpty()) {
                sb.append("Based on your actual spending, you can save an estimated **")
                        .append(fmt(sym, snapshot.estimatedMonthlySavingsPotential()))
                        .append("/month** by targeting these categories:\n");
                for (AiBudgetRecommendationDto rec : snapshot.budgetRecommendations().stream().limit(3).toList()) {
                    if (rec.potentialSavings().compareTo(BigDecimal.ZERO) > 0) {
                        sb.append("- **").append(rec.category()).append("**: cap at ")
                                .append(fmt(sym, rec.recommendedMonthlyBudget()))
                                .append(" (currently ").append(fmt(sym, rec.currentMonthlySpend()))
                                .append(", saves ").append(fmt(sym, rec.potentialSavings())).append(")\n");
                    }
                }
                return sb.toString().trim();
            }
        }

        if (q.contains("highest") || q.contains("most") || q.contains("top") || q.contains("biggest")) {
            if (top != null) {
                return String.format(
                        "Your highest spending category is **%s** with **%s** (%.1f%% of your %s total expenses across %d transactions).",
                        top.category(),
                        fmt(sym, top.totalAmount()),
                        top.percentage(),
                        fmt(sym, snapshot.totalExpenses()),
                        top.transactionCount()
                );
            }
        }

        return String.format(
                "Here's your verified financial snapshot: Total Income is **%s**, Total Expenses are **%s**, and Net Balance is **%s** (%.1f%% savings rate). Your highest spending category is **%s** (%s). Ask me about any category, monthly comparison, or how to cut unnecessary costs!",
                fmt(sym, snapshot.totalIncome()),
                fmt(sym, snapshot.totalExpenses()),
                fmt(sym, snapshot.netBalance()),
                snapshot.savingsRatePercent(),
                top != null ? top.category() : "N/A",
                top != null ? fmt(sym, top.totalAmount()) : fmt(sym, BigDecimal.ZERO)
        );
    }

    private YearMonth resolveAnchorMonth(List<Transaction> transactions) {
        YearMonth now = YearMonth.now();
        boolean hasCurrentMonth = transactions.stream()
                .anyMatch(tx -> tx.getDate() != null && YearMonth.from(tx.getDate()).equals(now));
        if (hasCurrentMonth) {
            return now;
        }
        return transactions.stream()
                .map(tx -> tx.getDate())
                .filter(Objects::nonNull)
                .map(date -> YearMonth.from(date))
                .max(Comparator.naturalOrder())
                .orElse(now);
    }

    private List<AiCategoryStatDto> computeCategoryStats(
            List<Transaction> expenses,
            BigDecimal totalExpenses,
            YearMonth currentMonth,
            YearMonth previousMonth) {

        Map<String, List<Transaction>> byCategory = new LinkedHashMap<>();
        for (Transaction tx : expenses) {
            String cat = (tx.getCategory() != null && !tx.getCategory().isBlank())
                    ? scopeService.sanitizeLabel(tx.getCategory(), 50)
                    : "General";
            byCategory.computeIfAbsent(cat, k -> new ArrayList<>()).add(tx);
        }

        List<AiCategoryStatDto> stats = new ArrayList<>();
        for (Map.Entry<String, List<Transaction>> entry : byCategory.entrySet()) {
            String category = entry.getKey();
            List<Transaction> list = entry.getValue();

            BigDecimal total = BigDecimal.ZERO;
            BigDecimal currAmt = BigDecimal.ZERO;
            BigDecimal prevAmt = BigDecimal.ZERO;

            for (Transaction tx : list) {
                BigDecimal amt = tx.getAmount().abs();
                total = total.add(amt);
                if (tx.getDate() != null) {
                    YearMonth ym = YearMonth.from(tx.getDate());
                    if (ym.equals(currentMonth)) {
                        currAmt = currAmt.add(amt);
                    } else if (ym.equals(previousMonth)) {
                        prevAmt = prevAmt.add(amt);
                    }
                }
            }

            total = scale(total);
            currAmt = scale(currAmt);
            prevAmt = scale(prevAmt);

            double pct = totalExpenses.compareTo(BigDecimal.ZERO) > 0
                    ? total.multiply(BigDecimal.valueOf(100))
                    .divide(totalExpenses, 1, RoundingMode.HALF_UP)
                    .doubleValue()
                    : 0.0;

            Double momChange = null;
            if (prevAmt.compareTo(BigDecimal.ZERO) > 0) {
                momChange = currAmt.subtract(prevAmt)
                        .multiply(BigDecimal.valueOf(100))
                        .divide(prevAmt, 1, RoundingMode.HALF_UP)
                        .doubleValue();
            }

            stats.add(new AiCategoryStatDto(category, total, pct, list.size(), currAmt, prevAmt, momChange));
        }

        stats.sort((a, b) -> b.totalAmount().compareTo(a.totalAmount()));
        return stats;
    }

    private List<AiMonthlyTrendPointDto> computeMonthlyTrend(List<Transaction> transactions, YearMonth anchorMonth, int months) {
        Map<YearMonth, BigDecimal> incomeMap = new HashMap<>();
        Map<YearMonth, BigDecimal> expenseMap = new HashMap<>();

        for (Transaction tx : transactions) {
            if (tx.getDate() == null || tx.getAmount() == null) continue;
            YearMonth ym = YearMonth.from(tx.getDate());
            BigDecimal amt = tx.getAmount().abs();
            if (tx.getType() == TransactionType.INCOME) {
                incomeMap.merge(ym, amt, (a, b) -> a.add(b));
            } else if (tx.getType() == TransactionType.EXPENSE) {
                expenseMap.merge(ym, amt, (a, b) -> a.add(b));
            }
        }

        List<AiMonthlyTrendPointDto> trend = new ArrayList<>();
        for (int i = months - 1; i >= 0; i--) {
            YearMonth ym = anchorMonth.minusMonths(i);
            BigDecimal inc = scale(incomeMap.getOrDefault(ym, BigDecimal.ZERO));
            BigDecimal exp = scale(expenseMap.getOrDefault(ym, BigDecimal.ZERO));
            BigDecimal net = scale(inc.subtract(exp));
            String label = ym.getMonth().getDisplayName(TextStyle.SHORT, Locale.ENGLISH) + " '" + String.format("%02d", ym.getYear() % 100);
            trend.add(new AiMonthlyTrendPointDto(ym.toString(), label, inc, exp, net));
        }
        return trend;
    }

    private AiMonthlyComparisonDto computeMonthlyComparison(
            List<Transaction> transactions,
            YearMonth currentMonth,
            YearMonth previousMonth) {

        BigDecimal currExp = BigDecimal.ZERO;
        BigDecimal prevExp = BigDecimal.ZERO;
        BigDecimal currInc = BigDecimal.ZERO;
        BigDecimal prevInc = BigDecimal.ZERO;

        for (Transaction tx : transactions) {
            if (tx.getDate() == null || tx.getAmount() == null) continue;
            YearMonth ym = YearMonth.from(tx.getDate());
            BigDecimal amt = tx.getAmount().abs();
            if (ym.equals(currentMonth)) {
                if (tx.getType() == TransactionType.EXPENSE) currExp = currExp.add(amt);
                else if (tx.getType() == TransactionType.INCOME) currInc = currInc.add(amt);
            } else if (ym.equals(previousMonth)) {
                if (tx.getType() == TransactionType.EXPENSE) prevExp = prevExp.add(amt);
                else if (tx.getType() == TransactionType.INCOME) prevInc = prevInc.add(amt);
            }
        }

        currExp = scale(currExp);
        prevExp = scale(prevExp);
        currInc = scale(currInc);
        prevInc = scale(prevInc);

        Double changePct = null;
        String trend = "STABLE";
        if (prevExp.compareTo(BigDecimal.ZERO) > 0) {
            changePct = currExp.subtract(prevExp)
                    .multiply(BigDecimal.valueOf(100))
                    .divide(prevExp, 1, RoundingMode.HALF_UP)
                    .doubleValue();
            if (changePct > 5.0) trend = "INCREASED";
            else if (changePct < -5.0) trend = "DECREASED";
        } else if (currExp.compareTo(BigDecimal.ZERO) > 0) {
            trend = "NEW_ACTIVITY";
        }

        return new AiMonthlyComparisonDto(
                formatYearMonth(currentMonth),
                formatYearMonth(previousMonth),
                currExp,
                prevExp,
                currInc,
                prevInc,
                changePct,
                trend
        );
    }

    private List<AiUnnecessaryExpenseDto> detectUnnecessaryExpenses(List<Transaction> expenses, YearMonth anchorMonth) {
        if (expenses.isEmpty()) return List.of();

        // Group repeated title+category patterns to detect frequent small leaks or discretionary splurges
        Map<String, List<Transaction>> groupedByTitle = new LinkedHashMap<>();
        for (Transaction tx : expenses) {
            String title = scopeService.sanitizeLabel(tx.getTitle(), 60);
            String cat = scopeService.sanitizeLabel(tx.getCategory(), 40);
            String key = title.toLowerCase(Locale.ROOT) + "::" + cat.toLowerCase(Locale.ROOT);
            groupedByTitle.computeIfAbsent(key, k -> new ArrayList<>()).add(tx);
        }

        BigDecimal avgExpense = sumExpenseAmounts(expenses)
                .divide(BigDecimal.valueOf(expenses.size()), 2, RoundingMode.HALF_UP);

        List<AiUnnecessaryExpenseDto> flagged = new ArrayList<>();
        for (List<Transaction> group : groupedByTitle.values()) {
            Transaction sample = group.get(0);
            String title = scopeService.sanitizeLabel(sample.getTitle(), 60);
            String category = scopeService.sanitizeLabel(sample.getCategory(), 40);
            int freq = group.size();
            BigDecimal sum = scale(sumExpenseAmounts(group));

            boolean isDiscretionary = matchesKeywords(category, DISCRETIONARY_KEYWORDS)
                    || matchesKeywords(title, DISCRETIONARY_KEYWORDS);
            boolean isEssential = matchesKeywords(category, ESSENTIAL_KEYWORDS) && !matchesKeywords(title, DISCRETIONARY_KEYWORDS);

            if (isDiscretionary && freq >= 2) {
                BigDecimal savings = scale(sum.multiply(BigDecimal.valueOf(0.35)));
                flagged.add(new AiUnnecessaryExpenseDto(
                        title, category, sum, freq,
                        "Frequent discretionary spending (" + freq + "x) that adds up quickly.",
                        savings
                ));
            } else if (isDiscretionary && sum.compareTo(avgExpense.multiply(BigDecimal.valueOf(1.25))) > 0) {
                BigDecimal savings = scale(sum.multiply(BigDecimal.valueOf(0.25)));
                flagged.add(new AiUnnecessaryExpenseDto(
                        title, category, sum, freq,
                        "Above-average non-essential outflow.",
                        savings
                ));
            } else if (!isEssential && freq >= 3) {
                BigDecimal savings = scale(sum.multiply(BigDecimal.valueOf(0.20)));
                flagged.add(new AiUnnecessaryExpenseDto(
                        title, category, sum, freq,
                        "Repeated recurring expense (" + freq + "x) worth reviewing.",
                        savings
                ));
            }
        }

        flagged.sort((a, b) -> b.totalAmount().compareTo(a.totalAmount()));
        return flagged.stream().limit(5).toList();
    }

    private List<AiAnomalyAlertDto> detectAnomalies(
            List<Transaction> expenses,
            List<AiCategoryStatDto> categoryStats,
            YearMonth anchorMonth,
            String sym) {

        List<AiAnomalyAlertDto> alerts = new ArrayList<>();

        // 1. Category spike alerts (current month vs previous month >= 35%)
        for (AiCategoryStatDto cat : categoryStats) {
            if (cat.monthOverMonthChangePercent() != null
                    && cat.monthOverMonthChangePercent() >= 35.0
                    && cat.currentMonthAmount().compareTo(BigDecimal.TEN) > 0) {
                String severity = cat.monthOverMonthChangePercent() >= 75.0 ? "HIGH" : "MEDIUM";
                alerts.add(new AiAnomalyAlertDto(
                        cat.category(),
                        cat.category() + " Spike",
                        severity,
                        cat.category() + " spending jumped " + formatDouble(cat.monthOverMonthChangePercent())
                                + "% (" + fmt(sym, cat.currentMonthAmount()) + " vs " + fmt(sym, cat.previousMonthAmount()) + " last month).",
                        cat.currentMonthAmount(),
                        cat.monthOverMonthChangePercent()
                ));
            }
        }

        // 2. Single-transaction outlier alerts (> 2.3x average expense when >= 4 expenses exist)
        if (expenses.size() >= 4) {
            BigDecimal avg = sumExpenseAmounts(expenses)
                    .divide(BigDecimal.valueOf(expenses.size()), 2, RoundingMode.HALF_UP);
            BigDecimal threshold = avg.multiply(BigDecimal.valueOf(2.3));

            expenses.stream()
                    .filter(t -> t.getAmount().abs().compareTo(threshold) > 0)
                    .max(Comparator.comparing(t -> t.getAmount().abs()))
                    .ifPresent(outlier -> {
                        double spikePct = avg.compareTo(BigDecimal.ZERO) > 0
                                ? outlier.getAmount().abs().subtract(avg)
                                .multiply(BigDecimal.valueOf(100))
                                .divide(avg, 1, RoundingMode.HALF_UP)
                                .doubleValue()
                                : 0.0;
                        String title = scopeService.sanitizeLabel(outlier.getTitle(), 60);
                        String cat = scopeService.sanitizeLabel(outlier.getCategory(), 40);
                        alerts.add(new AiAnomalyAlertDto(
                                cat,
                                title,
                                "MEDIUM",
                                "Unusually large single expense \"" + title + "\" (" + fmt(sym, outlier.getAmount().abs())
                                        + ") is " + formatDouble(spikePct) + "% above your average transaction (" + fmt(sym, avg) + ").",
                                scale(outlier.getAmount().abs()),
                                spikePct
                        ));
                    });
        }

        return alerts.stream().limit(4).toList();
    }

    private List<AiBudgetRecommendationDto> computeBudgetRecommendations(
            List<Transaction> expenses,
            List<AiCategoryStatDto> categoryStats,
            BigDecimal totalIncome,
            YearMonth anchorMonth,
            String sym) {

        if (categoryStats.isEmpty()) return List.of();

        // Count distinct active expense months to calculate monthly historical averages accurately
        long activeMonths = Math.max(1L, expenses.stream()
                .map(tx -> tx.getDate())
                .filter(Objects::nonNull)
                .map(date -> YearMonth.from(date))
                .distinct()
                .count());

        List<AiBudgetRecommendationDto> recommendations = new ArrayList<>();
        for (AiCategoryStatDto cat : categoryStats.stream().limit(6).toList()) {
            BigDecimal avgMonthly = scale(cat.totalAmount().divide(BigDecimal.valueOf(activeMonths), 2, RoundingMode.HALF_UP));
            BigDecimal currentSpend = cat.currentMonthAmount().compareTo(BigDecimal.ZERO) > 0
                    ? cat.currentMonthAmount()
                    : avgMonthly;

            boolean isDiscretionary = matchesKeywords(cat.category(), DISCRETIONARY_KEYWORDS);
            boolean isEssential = matchesKeywords(cat.category(), ESSENTIAL_KEYWORDS);

            BigDecimal recommended;
            String priority;
            String rationale;

            if (isDiscretionary) {
                recommended = scale(avgMonthly.multiply(BigDecimal.valueOf(0.80)));
                priority = currentSpend.compareTo(recommended) > 0 ? "HIGH" : "MEDIUM";
                rationale = "Discretionary category — trimming 20% from your " + fmt(sym, avgMonthly) + "/mo average creates immediate savings.";
            } else if (isEssential) {
                recommended = scale(avgMonthly.multiply(BigDecimal.valueOf(0.95)));
                priority = "LOW";
                rationale = "Core essential category — set a realistic ceiling near your " + fmt(sym, avgMonthly) + "/mo baseline.";
            } else {
                recommended = scale(avgMonthly.multiply(BigDecimal.valueOf(0.88)));
                priority = "MEDIUM";
                rationale = "Targeting a modest 12% optimization below your " + fmt(sym, avgMonthly) + "/mo average keeps spending balanced.";
            }

            // Round recommended budget to clean whole unit when >= 100
            if (recommended.compareTo(BigDecimal.valueOf(100)) >= 0) {
                recommended = recommended.setScale(0, RoundingMode.HALF_UP).setScale(2, RoundingMode.UNNECESSARY);
            }

            BigDecimal potentialSavings = currentSpend.compareTo(recommended) > 0
                    ? scale(currentSpend.subtract(recommended))
                    : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

            String status;
            if (currentSpend.compareTo(recommended.multiply(BigDecimal.valueOf(1.10))) > 0) {
                status = "OVER_BUDGET";
            } else if (currentSpend.compareTo(recommended) > 0) {
                status = "WATCH";
            } else {
                status = "ON_TRACK";
            }

            recommendations.add(new AiBudgetRecommendationDto(
                    cat.category(),
                    currentSpend,
                    avgMonthly,
                    recommended,
                    potentialSavings,
                    priority,
                    status,
                    rationale
            ));
        }

        return recommendations;
    }

    private int computeHealthScore(
            BigDecimal totalIncome,
            BigDecimal totalExpenses,
            double savingsRate,
            List<AiCategoryStatDto> categoryStats,
            List<AiAnomalyAlertDto> anomalies) {

        int score = 65;

        if (totalIncome.compareTo(BigDecimal.ZERO) > 0) {
            if (savingsRate >= 30) score += 25;
            else if (savingsRate >= 20) score += 18;
            else if (savingsRate >= 10) score += 8;
            else if (savingsRate >= 0) score -= 5;
            else score -= 25;
        } else if (totalExpenses.compareTo(BigDecimal.ZERO) > 0) {
            score -= 10;
        }

        if (!categoryStats.isEmpty() && categoryStats.get(0).percentage() > 55.0) {
            score -= 8;
        }

        score -= Math.min(15, anomalies.size() * 5);
        return Math.max(10, Math.min(98, score));
    }

    private String labelForHealthScore(int score) {
        if (score >= 82) return "Excellent";
        if (score >= 65) return "Healthy";
        if (score >= 45) return "Needs Attention";
        return "Critical";
    }

    private double computeSavingsRate(BigDecimal income, BigDecimal expenses) {
        if (income.compareTo(BigDecimal.ZERO) <= 0) {
            return 0.0;
        }
        return income.subtract(expenses)
                .multiply(BigDecimal.valueOf(100))
                .divide(income, 1, RoundingMode.HALF_UP)
                .doubleValue();
    }

    private String buildSanitizedPromptContext(
            String currency,
            String symbol,
            int totalTx,
            BigDecimal totalIncome,
            BigDecimal totalExpenses,
            BigDecimal netBalance,
            double savingsRate,
            int healthScore,
            String healthLabel,
            YearMonth anchorMonth,
            YearMonth previousMonth,
            List<AiCategoryStatDto> categories,
            AiMonthlyComparisonDto mom,
            List<AiUnnecessaryExpenseDto> unnecessary,
            List<AiAnomalyAlertDto> anomalies,
            List<AiBudgetRecommendationDto> budgets,
            BigDecimal savingsPotential,
            List<Transaction> recentExpenses,
            Optional<AllowanceCycle> activeCycle) {

        StringBuilder sb = new StringBuilder();
        sb.append("CURRENCY: ").append(currency).append(" (symbol: ").append(symbol).append(")\n");
        sb.append("SUMMARY: transactions=").append(totalTx)
                .append(", totalIncome=").append(fmt(symbol, totalIncome))
                .append(", totalExpenses=").append(fmt(symbol, totalExpenses))
                .append(", netBalance=").append(fmt(symbol, netBalance))
                .append(", savingsRate=").append(formatDouble(savingsRate)).append("%")
                .append(", healthScore=").append(healthScore).append("/100 (").append(healthLabel).append(")\n");

        sb.append("MONTHLY_COMPARISON: ")
                .append(mom.currentMonthLabel()).append(" expense=").append(fmt(symbol, mom.currentMonthExpense()))
                .append(" (income=").append(fmt(symbol, mom.currentMonthIncome())).append(") vs ")
                .append(mom.previousMonthLabel()).append(" expense=").append(fmt(symbol, mom.previousMonthExpense()))
                .append(" (income=").append(fmt(symbol, mom.previousMonthIncome())).append(")");
        if (mom.expenseChangePercent() != null) {
            sb.append(", change=").append(formatDouble(mom.expenseChangePercent())).append("%");
        }
        sb.append("\n");

        sb.append("CATEGORIES:\n");
        for (AiCategoryStatDto c : categories.stream().limit(10).toList()) {
            sb.append("- ").append(c.category())
                    .append(": total=").append(fmt(symbol, c.totalAmount()))
                    .append(" (").append(formatDouble(c.percentage())).append("%, ")
                    .append(c.transactionCount()).append(" tx)")
                    .append(", ").append(mom.currentMonthLabel()).append("=").append(fmt(symbol, c.currentMonthAmount()))
                    .append(", ").append(mom.previousMonthLabel()).append("=").append(fmt(symbol, c.previousMonthAmount()))
                    .append("\n");
        }

        if (!unnecessary.isEmpty()) {
            sb.append("FLAGGED_FREQUENT_OR_DISCRETIONARY:\n");
            for (AiUnnecessaryExpenseDto u : unnecessary) {
                sb.append("- ").append(u.title()).append(" [").append(u.category()).append("]: ")
                        .append(fmt(symbol, u.totalAmount())).append(" (").append(u.frequency()).append("x), potentialSave=")
                        .append(fmt(symbol, u.potentialMonthlySavings())).append("\n");
            }
        }

        if (!anomalies.isEmpty()) {
            sb.append("ANOMALIES:\n");
            for (AiAnomalyAlertDto a : anomalies) {
                sb.append("- [").append(a.severity()).append("] ").append(a.message()).append("\n");
            }
        }

        if (!budgets.isEmpty()) {
            sb.append("RECOMMENDED_MONTHLY_BUDGETS (totalPotentialSavings=").append(fmt(symbol, savingsPotential)).append("):\n");
            for (AiBudgetRecommendationDto b : budgets) {
                sb.append("- ").append(b.category()).append(": current=").append(fmt(symbol, b.currentMonthlySpend()))
                        .append(", recommended=").append(fmt(symbol, b.recommendedMonthlyBudget()))
                        .append(", savings=").append(fmt(symbol, b.potentialSavings()))
                        .append(" [").append(b.status()).append("]\n");
            }
        }

        activeCycle.ifPresent(cycle -> sb.append("ACTIVE_STUDENT_ALLOWANCE: ")
                .append(scopeService.sanitizeLabel(cycle.getName(), 60))
                .append(", allowance=").append(fmt(symbol, cycle.getAllowanceAmount()))
                .append(", fixedExpenses=").append(fmt(symbol, cycle.getFixedExpenses()))
                .append(", emergencyReserve=").append(fmt(symbol, cycle.getEmergencyReserve()))
                .append(", period=").append(cycle.getStartDate()).append("..").append(cycle.getEndDate()).append("\n"));

        sb.append("RECENT_EXPENSES (anonymized, no IDs):\n");
        for (Transaction tx : recentExpenses.stream().limit(20).toList()) {
            sb.append("- ").append(tx.getDate()).append(" | ")
                    .append(scopeService.sanitizeLabel(tx.getCategory(), 35)).append(" | ")
                    .append(scopeService.sanitizeLabel(tx.getTitle(), 50)).append(" | ")
                    .append(fmt(symbol, tx.getAmount().abs())).append("\n");
        }

        return sb.toString();
    }

    private boolean matchesKeywords(String value, Set<String> keywords) {
        if (value == null || value.isBlank()) return false;
        String lower = value.toLowerCase(Locale.ROOT);
        for (String kw : keywords) {
            if (lower.contains(kw)) {
                return true;
            }
        }
        return false;
    }

    private String formatYearMonth(YearMonth ym) {
        return ym.getMonth().getDisplayName(TextStyle.FULL, Locale.ENGLISH) + " " + ym.getYear();
    }

    public static String normalizeCurrency(String currencyCode) {
        if (currencyCode == null || currencyCode.isBlank()) {
            return "INR";
        }
        String upper = currencyCode.trim().toUpperCase(Locale.ROOT);
        return switch (upper) {
            case "USD", "INR", "EUR", "GBP", "CAD", "AUD", "JPY", "AED" -> upper;
            default -> "INR";
        };
    }

    public static String currencySymbol(String code) {
        return switch (code) {
            case "USD" -> "$";
            case "EUR" -> "€";
            case "GBP" -> "£";
            case "CAD" -> "CA$";
            case "AUD" -> "AU$";
            case "JPY" -> "¥";
            case "AED" -> "AED ";
            default -> "₹";
        };
    }

    private String fmt(String symbol, BigDecimal amount) {
        BigDecimal val = amount != null ? scale(amount) : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        return symbol + val.toPlainString();
    }

    private BigDecimal sumExpenseAmounts(List<Transaction> list) {
        BigDecimal total = BigDecimal.ZERO;
        if (list == null) return total;
        for (Transaction tx : list) {
            if (tx != null && tx.getAmount() != null) {
                total = total.add(tx.getAmount().abs());
            }
        }
        return total;
    }

    private BigDecimal scale(BigDecimal val) {
        return val.setScale(2, RoundingMode.HALF_UP);
    }

    private String formatDouble(double value) {
        return String.format(Locale.ENGLISH, "%.1f", value);
    }

    /**
     * Immutable internal snapshot holding deterministic analytics + sanitized prompt context.
     */
    public record FinancialSnapshot(
            boolean hasData,
            String currency,
            String currencySymbol,
            int totalTransactions,
            BigDecimal totalIncome,
            BigDecimal totalExpenses,
            BigDecimal netBalance,
            double savingsRatePercent,
            int healthScore,
            String healthScoreLabel,
            AiCategoryStatDto biggestCategory,
            List<AiCategoryStatDto> topCategories,
            List<AiCategoryStatDto> allCategories,
            List<AiMonthlyTrendPointDto> monthlyTrend,
            AiMonthlyComparisonDto monthlyComparison,
            List<AiUnnecessaryExpenseDto> unnecessaryExpenses,
            List<AiBudgetRecommendationDto> budgetRecommendations,
            List<AiAnomalyAlertDto> anomalyAlerts,
            BigDecimal estimatedMonthlySavingsPotential,
            String sanitizedPromptContext
    ) {
        public static FinancialSnapshot empty(String currency, String symbol) {
            YearMonth now = YearMonth.now();
            YearMonth prev = now.minusMonths(1);
            String currLabel = now.getMonth().getDisplayName(TextStyle.FULL, Locale.ENGLISH) + " " + now.getYear();
            String prevLabel = prev.getMonth().getDisplayName(TextStyle.FULL, Locale.ENGLISH) + " " + prev.getYear();
            BigDecimal zero = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
            return new FinancialSnapshot(
                    false,
                    currency,
                    symbol,
                    0,
                    zero,
                    zero,
                    zero,
                    0.0,
                    0,
                    "No Data",
                    null,
                    List.of(),
                    List.of(),
                    List.of(),
                    new AiMonthlyComparisonDto(currLabel, prevLabel, zero, zero, zero, zero, null, "NO_DATA"),
                    List.of(),
                    List.of(),
                    List.of(),
                    zero,
                    ""
            );
        }
    }
}
