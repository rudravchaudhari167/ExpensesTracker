import { formatCurrency, getCurrencySymbol } from './currency';
import { parseDateParts, computeMonthlyData, computeCategorySpending } from './analytics';

const DISCRETIONARY_KEYWORDS = [
  'coffee', 'cafe', 'latte', 'tea', 'snack', 'dining', 'food',
  'restaurant', 'takeout', 'delivery', 'entertainment', 'movie',
  'shopping', 'fashion', 'clothing', 'gaming', 'subscription', 'impulse', 'party',
];

function matchesDiscretionary(text = '') {
  const lower = String(text).toLowerCase();
  return DISCRETIONARY_KEYWORDS.some((kw) => lower.includes(kw));
}

function getMonthKey(dateVal) {
  const p = parseDateParts(dateVal);
  if (!p) return null;
  return `${p.year}-${String(p.month).padStart(2, '0')}`;
}

function formatMonthLabel(monthKey) {
  if (!monthKey) return 'Current Month';
  const [y, m] = monthKey.split('-').map(Number);
  const d = new Date(y, m - 1, 1);
  return d.toLocaleDateString('en-US', { month: 'long', year: 'numeric' });
}

function prevMonthKeyOf(monthKey) {
  const [y, m] = monthKey.split('-').map(Number);
  const d = new Date(y, m - 2, 1);
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}`;
}

/**
 * Computes an AI Insights Dashboard payload locally from displayed transactions
 * when running in Showcase/Offline mode or when the Spring Boot server is unreachable.
 */
export function buildOfflineAiInsights(transactions = [], summary = {}, currency = 'INR') {
  const sym = getCurrencySymbol(currency);
  if (!transactions || transactions.length === 0) {
    return {
      hasData: false,
      aiPowered: false,
      aiStatus: 'EMPTY_DATA',
      currency,
      totalTransactions: 0,
      totalIncome: 0,
      totalExpenses: 0,
      netBalance: 0,
      savingsRatePercent: 0,
      healthScoreLabel: 'No Data',
      healthScore: 0,
      biggestCategory: null,
      topCategories: [],
      monthlyTrend: [],
      monthlyComparison: {
        currentMonthLabel: 'Current Month',
        previousMonthLabel: 'Previous Month',
        currentMonthExpense: 0,
        previousMonthExpense: 0,
        currentMonthIncome: 0,
        previousMonthIncome: 0,
        expenseChangePercent: null,
        trendDirection: 'NO_DATA',
      },
      unnecessaryExpenses: [],
      budgetRecommendations: [],
      anomalyAlerts: [],
      estimatedMonthlySavingsPotential: 0,
      financialHealthSummary:
        'No transactions recorded yet. Add your income and expenses to unlock personalized insights.',
      spendingBehaviorSummary: 'Your ledger is currently empty.',
      moneyWastingHabits: [],
      reductionOpportunities: [],
      practicalSavingTips: ['Log your daily expenses and income for at least 7 days to build a baseline.'],
      budgetWarnings: [],
      generatedAt: new Date().toISOString(),
    };
  }

  const expenses = transactions.filter((t) => String(t.type || '').toUpperCase() === 'EXPENSE');
  const incomes = transactions.filter((t) => String(t.type || '').toUpperCase() === 'INCOME');
  const totalExpenses = expenses.reduce((s, t) => s + (Math.abs(Number(t.amount)) || 0), 0);
  const totalIncome = incomes.reduce((s, t) => s + (Math.abs(Number(t.amount)) || 0), 0);
  const netBalance = summary.balance ?? totalIncome - totalExpenses;
  const savingsRatePercent =
    totalIncome > 0 ? Math.round(((totalIncome - totalExpenses) / totalIncome) * 1000) / 10 : 0;

  // Anchor month: current calendar month if present, otherwise latest transaction month
  const now = new Date();
  const calendarKey = `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, '0')}`;
  const allMonthKeys = transactions.map((t) => getMonthKey(t.date)).filter(Boolean).sort();
  const anchorKey = allMonthKeys.includes(calendarKey)
    ? calendarKey
    : allMonthKeys[allMonthKeys.length - 1] || calendarKey;
  const prevKey = prevMonthKeyOf(anchorKey);

  const catTotals = computeCategorySpending(transactions);
  const catStats = catTotals.map((c) => {
    const matching = expenses.filter(
      (t) => (t.category || 'Uncategorized').trim().toLowerCase() === c.name.toLowerCase()
    );
    const currAmt = matching
      .filter((t) => getMonthKey(t.date) === anchorKey)
      .reduce((s, t) => s + (Math.abs(Number(t.amount)) || 0), 0);
    const prevAmt = matching
      .filter((t) => getMonthKey(t.date) === prevKey)
      .reduce((s, t) => s + (Math.abs(Number(t.amount)) || 0), 0);
    const momChange =
      prevAmt > 0 ? Math.round(((currAmt - prevAmt) / prevAmt) * 1000) / 10 : null;

    return {
      category: c.name,
      totalAmount: c.value,
      percentage: c.percentage,
      transactionCount: matching.length,
      currentMonthAmount: Math.round(currAmt * 100) / 100,
      previousMonthAmount: Math.round(prevAmt * 100) / 100,
      monthOverMonthChangePercent: momChange,
    };
  });

  const biggestCategory = catStats[0] || null;
  const topCategories = catStats.slice(0, 5);

  const monthlyTrend = computeMonthlyData(transactions, 6).map((m) => ({
    monthKey: m.key,
    label: m.label,
    income: m.income,
    expense: m.expense,
    netSavings: m.net,
  }));

  const currMonthExp = expenses
    .filter((t) => getMonthKey(t.date) === anchorKey)
    .reduce((s, t) => s + (Math.abs(Number(t.amount)) || 0), 0);
  const prevMonthExp = expenses
    .filter((t) => getMonthKey(t.date) === prevKey)
    .reduce((s, t) => s + (Math.abs(Number(t.amount)) || 0), 0);
  const currMonthInc = incomes
    .filter((t) => getMonthKey(t.date) === anchorKey)
    .reduce((s, t) => s + (Math.abs(Number(t.amount)) || 0), 0);
  const prevMonthInc = incomes
    .filter((t) => getMonthKey(t.date) === prevKey)
    .reduce((s, t) => s + (Math.abs(Number(t.amount)) || 0), 0);

  const expenseChangePercent =
    prevMonthExp > 0 ? Math.round(((currMonthExp - prevMonthExp) / prevMonthExp) * 1000) / 10 : null;

  const monthlyComparison = {
    currentMonthLabel: formatMonthLabel(anchorKey),
    previousMonthLabel: formatMonthLabel(prevKey),
    currentMonthExpense: Math.round(currMonthExp * 100) / 100,
    previousMonthExpense: Math.round(prevMonthExp * 100) / 100,
    currentMonthIncome: Math.round(currMonthInc * 100) / 100,
    previousMonthIncome: Math.round(prevMonthInc * 100) / 100,
    expenseChangePercent,
    trendDirection:
      expenseChangePercent === null
        ? 'NEW_ACTIVITY'
        : expenseChangePercent > 5
          ? 'INCREASED'
          : expenseChangePercent < -5
            ? 'DECREASED'
            : 'STABLE',
  };

  // Detect unnecessary / discretionary expenses
  const avgExp = expenses.length > 0 ? totalExpenses / expenses.length : 0;
  const titleMap = new Map();
  expenses.forEach((t) => {
    const title = (t.title || 'Expense').trim();
    const category = (t.category || 'General').trim();
    const key = `${title.toLowerCase()}::${category.toLowerCase()}`;
    if (!titleMap.has(key)) titleMap.set(key, []);
    titleMap.get(key).push(t);
  });

  const unnecessaryExpenses = [];
  titleMap.forEach((group) => {
    const sample = group[0];
    const sum = group.reduce((s, t) => s + (Math.abs(Number(t.amount)) || 0), 0);
    const isDisc = matchesDiscretionary(sample.category) || matchesDiscretionary(sample.title);
    if (isDisc && (group.length >= 2 || sum > avgExp * 1.1)) {
      unnecessaryExpenses.push({
        title: sample.title,
        category: sample.category,
        totalAmount: Math.round(sum * 100) / 100,
        frequency: group.length,
        reason:
          group.length >= 2
            ? `Repeated discretionary spending (${group.length}x) that adds up.`
            : 'Discretionary non-essential outflow.',
        potentialMonthlySavings: Math.round(sum * 0.25 * 100) / 100,
      });
    }
  });
  unnecessaryExpenses.sort((a, b) => b.totalAmount - a.totalAmount);

  const activeMonths = Math.max(1, new Set(expenses.map((t) => getMonthKey(t.date)).filter(Boolean)).size);
  const budgetRecommendations = catStats.slice(0, 6).map((cat) => {
    const avgMonthly = cat.totalAmount / activeMonths;
    const currentMonthlySpend = cat.currentMonthAmount > 0 ? cat.currentMonthAmount : avgMonthly;
    const isDisc = matchesDiscretionary(cat.category);
    const recommended = Math.round(avgMonthly * (isDisc ? 0.8 : 0.92) * 100) / 100;
    const potentialSavings =
      currentMonthlySpend > recommended ? Math.round((currentMonthlySpend - recommended) * 100) / 100 : 0;
    return {
      category: cat.category,
      currentMonthlySpend: Math.round(currentMonthlySpend * 100) / 100,
      averageMonthlySpend: Math.round(avgMonthly * 100) / 100,
      recommendedMonthlyBudget: recommended,
      potentialSavings,
      priority: isDisc ? 'HIGH' : 'MEDIUM',
      status:
        currentMonthlySpend > recommended * 1.1
          ? 'OVER_BUDGET'
          : currentMonthlySpend > recommended
            ? 'WATCH'
            : 'ON_TRACK',
      rationale: isDisc
        ? `Discretionary category — trimming 20% from ${formatCurrency(avgMonthly, currency)}/mo builds fast savings.`
        : `Target a disciplined ceiling near ${formatCurrency(recommended, currency)}/mo.`,
    };
  });

  const estimatedMonthlySavingsPotential = Math.round(
    budgetRecommendations.reduce((s, b) => s + b.potentialSavings, 0) * 100
  ) / 100;

  let healthScore = 65;
  if (totalIncome > 0) {
    if (savingsRatePercent >= 30) healthScore += 25;
    else if (savingsRatePercent >= 20) healthScore += 18;
    else if (savingsRatePercent >= 10) healthScore += 8;
    else if (savingsRatePercent < 0) healthScore -= 20;
  }
  if (biggestCategory && biggestCategory.percentage > 55) healthScore -= 8;
  healthScore = Math.max(15, Math.min(96, healthScore));
  const healthScoreLabel =
    healthScore >= 82
      ? 'Excellent'
      : healthScore >= 65
        ? 'Healthy'
        : healthScore >= 45
          ? 'Needs Attention'
          : 'Critical';

  return {
    hasData: true,
    aiPowered: false,
    aiStatus: 'OFFLINE_SMART_ENGINE',
    currency,
    totalTransactions: transactions.length,
    totalIncome,
    totalExpenses,
    netBalance,
    savingsRatePercent,
    healthScoreLabel,
    healthScore,
    biggestCategory,
    topCategories,
    monthlyTrend,
    monthlyComparison,
    unnecessaryExpenses: unnecessaryExpenses.slice(0, 5),
    budgetRecommendations,
    anomalyAlerts: [],
    estimatedMonthlySavingsPotential,
    financialHealthSummary: `Your financial health score is ${healthScore}/100 (${healthScoreLabel}). Across ${transactions.length} visible transactions, you have ${formatCurrency(totalIncome, currency)} in income and ${formatCurrency(totalExpenses, currency)} in expenses (${savingsRatePercent}% savings rate).`,
    spendingBehaviorSummary: biggestCategory
      ? `${biggestCategory.category} is your largest spending area at ${formatCurrency(biggestCategory.totalAmount, currency)} (${biggestCategory.percentage}% of total expenses).`
      : 'No expenses logged yet.',
    moneyWastingHabits: unnecessaryExpenses
      .slice(0, 3)
      .map((u) => `${u.title} (${u.category}): ${formatCurrency(u.totalAmount, currency)} — ${u.reason}`),
    reductionOpportunities: budgetRecommendations
      .filter((b) => b.potentialSavings > 0)
      .slice(0, 3)
      .map(
        (b) =>
          `Trim ${b.category} from ${formatCurrency(b.currentMonthlySpend, currency)} to ${formatCurrency(b.recommendedMonthlyBudget, currency)} to save ${formatCurrency(b.potentialSavings, currency)}/month.`
      ),
    practicalSavingTips: [
      estimatedMonthlySavingsPotential > 0
        ? `Following the recommended category budgets can save roughly ${formatCurrency(estimatedMonthlySavingsPotential, currency)}/month.`
        : 'Keep discretionary spending under 30% of your monthly income.',
      `Set a weekly cap on ${biggestCategory ? biggestCategory.category : 'discretionary purchases'} and track every outflow.`,
      `Keep at least ${sym}2,000+ in a dedicated reserve buffer before non-essential shopping.`,
    ],
    budgetWarnings:
      totalIncome > 0 && totalExpenses > totalIncome
        ? [`Total expenses (${formatCurrency(totalExpenses, currency)}) exceed total income (${formatCurrency(totalIncome, currency)}).`]
        : [],
    generatedAt: new Date().toISOString(),
  };
}

/**
 * Answers user questions locally from the displayed transactions when running in Showcase/Offline mode.
 */
export function buildOfflineAiChatReply(message, transactions = [], summary = {}, currency = 'INR') {
  const insights = buildOfflineAiInsights(transactions, summary, currency);
  if (!insights.hasData) {
    return {
      reply:
        "You don't have any transactions yet! Add an expense or income using the **Add** button, and I'll analyze your spending habits right away.",
      aiPowered: false,
      aiStatus: 'EMPTY_DATA',
    };
  }

  const q = String(message || '').toLowerCase().trim();
  const top = insights.biggestCategory;
  const mom = insights.monthlyComparison;

  if (/^(hi|hello|hey|hola|namaste|good\s+(morning|afternoon|evening))[!.,?\s]*$/i.test(q)) {
    return {
      reply: `Hello! 👋 Here's a quick snapshot of your finances:\n- **Total Income:** ${formatCurrency(insights.totalIncome, currency)}\n- **Total Expenses:** ${formatCurrency(insights.totalExpenses, currency)}\n- **Net Balance:** ${formatCurrency(insights.netBalance, currency)} (${insights.savingsRatePercent}% savings rate)\n${top ? `- **Top Category:** ${top.category} (${formatCurrency(top.totalAmount, currency)})\n` : ''}\nAsk me things like *"Where am I wasting the most money?"*, *"Compare my spending this month with last month"*, or *"How can I save ${getCurrencySymbol(currency)}2,000 next month?"*`,
      aiPowered: false,
      aiStatus: 'OFFLINE_SMART_ENGINE',
    };
  }

  // Match category question
  for (const cat of insights.topCategories) {
    const catLower = cat.category.toLowerCase();
    const firstWord = catLower.split(/[\s&/]+/)[0];
    if (q.includes(catLower) || (firstWord.length >= 3 && q.includes(firstWord))) {
      return {
        reply: `You spent **${formatCurrency(cat.currentMonthAmount, currency)}** on **${cat.category}** in ${mom.currentMonthLabel} (and **${formatCurrency(cat.totalAmount, currency)}** total across ${cat.transactionCount} transaction(s), which is ${cat.percentage}% of your expenses).`,
        aiPowered: false,
        aiStatus: 'OFFLINE_SMART_ENGINE',
      };
    }
  }

  if (q.includes('compare') || q.includes('last month') || q.includes('previous month')) {
    const pctText =
      mom.expenseChangePercent !== null
        ? `That's a **${Math.abs(mom.expenseChangePercent)}% ${mom.expenseChangePercent >= 0 ? 'increase' : 'decrease'}** compared to ${mom.previousMonthLabel}.`
        : `No expenses were recorded in ${mom.previousMonthLabel} for comparison.`;
    return {
      reply: `In **${mom.currentMonthLabel}**, your expenses are **${formatCurrency(mom.currentMonthExpense, currency)}** (income: ${formatCurrency(mom.currentMonthIncome, currency)}), compared to **${formatCurrency(mom.previousMonthExpense, currency)}** in **${mom.previousMonthLabel}**. ${pctText}`,
      aiPowered: false,
      aiStatus: 'OFFLINE_SMART_ENGINE',
    };
  }

  if (q.includes('wasting') || q.includes('unnecessary') || q.includes('excessive')) {
    if (insights.unnecessaryExpenses.length > 0) {
      const list = insights.unnecessaryExpenses
        .slice(0, 3)
        .map(
          (u) =>
            `- **${u.title}** (${u.category}): ${formatCurrency(u.totalAmount, currency)} across ${u.frequency} purchase(s)`
        )
        .join('\n');
      return {
        reply: `Here are your top potential money-leaks:\n${list}\n\nTrimming these discretionary items could save around **${formatCurrency(insights.estimatedMonthlySavingsPotential, currency)}/month**.`,
        aiPowered: false,
        aiStatus: 'OFFLINE_SMART_ENGINE',
      };
    }
    return {
      reply: top
        ? `No frequent micro-leaks were flagged, though **${top.category}** makes up **${top.percentage}%** (${formatCurrency(top.totalAmount, currency)}) of your spending.`
        : 'Your spending looks balanced across categories!',
      aiPowered: false,
      aiStatus: 'OFFLINE_SMART_ENGINE',
    };
  }

  if (q.includes('save') || q.includes('budget') || q.includes('reduce')) {
    const cuts = insights.budgetRecommendations
      .filter((b) => b.potentialSavings > 0)
      .slice(0, 3)
      .map(
        (b) =>
          `- **${b.category}**: cap at ${formatCurrency(b.recommendedMonthlyBudget, currency)} (saves ${formatCurrency(b.potentialSavings, currency)}/mo)`
      )
      .join('\n');
    return {
      reply: cuts
        ? `You can save an estimated **${formatCurrency(insights.estimatedMonthlySavingsPotential, currency)}/month** by trimming these categories:\n${cuts}`
        : `Focus on keeping discretionary purchases under 30% of your ${formatCurrency(insights.totalIncome, currency)} income.`,
      aiPowered: false,
      aiStatus: 'OFFLINE_SMART_ENGINE',
    };
  }

  if (q.includes('highest') || q.includes('most') || q.includes('top') || q.includes('biggest')) {
    return {
      reply: top
        ? `Your highest spending category is **${top.category}** at **${formatCurrency(top.totalAmount, currency)}** (${top.percentage}% of total expenses across ${top.transactionCount} transaction(s)).`
        : 'No expense categories recorded yet.',
      aiPowered: false,
      aiStatus: 'OFFLINE_SMART_ENGINE',
    };
  }

  return {
    reply: `Based on your ${insights.totalTransactions} recorded transactions: Income is **${formatCurrency(insights.totalIncome, currency)}**, Expenses are **${formatCurrency(insights.totalExpenses, currency)}**, and Net Balance is **${formatCurrency(insights.netBalance, currency)}** (${insights.savingsRatePercent}% savings rate). ${top ? `Your highest category is **${top.category}** (${formatCurrency(top.totalAmount, currency)}).` : ''} Ask me about any category, monthly comparison, or how to save more!`,
    aiPowered: false,
    aiStatus: 'OFFLINE_SMART_ENGINE',
  };
}
