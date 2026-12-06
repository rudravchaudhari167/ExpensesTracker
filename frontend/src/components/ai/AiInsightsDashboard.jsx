import React, { useState, useEffect, useCallback } from 'react';
import {
  ResponsiveContainer,
  BarChart,
  Bar,
  XAxis,
  YAxis,
  Tooltip,
  CartesianGrid,
} from 'recharts';
import {
  Sparkles,
  BrainCircuit,
  RefreshCw,
  TrendingUp,
  TrendingDown,
  AlertTriangle,
  ShieldAlert,
  PiggyBank,
  Scissors,
  Lightbulb,
  MessageSquareText,
  Target,
  Flame,
  Plus,
  CheckCircle2,
} from 'lucide-react';
import aiService from '../../services/aiService';
import { formatCurrency } from '../../utils/currency';
import { CategoryIcon } from '../../utils/categoryIcons';
import { buildOfflineAiInsights } from '../../utils/aiFallback';
import { UserAvatar } from '../common/UserAvatar';
import './AiInsightsDashboard.css';

const CATEGORY_COLORS = ['#E87952', '#5B4E7E', '#3E6B3B', '#E5A93B', '#2C5C8A'];

function MonthlyChartTooltip({ active, payload, label, currency }) {
  if (!active || !payload || !payload.length) return null;
  const row = payload[0]?.payload || {};
  return (
    <div className="ai-chart-tooltip card-surface">
      <div className="ai-tooltip-title">{label}</div>
      <div className="ai-tooltip-row">
        <span className="ai-dot income" />
        <span>Income:</span>
        <strong className="tabular-nums">{formatCurrency(row.income || 0, currency)}</strong>
      </div>
      <div className="ai-tooltip-row">
        <span className="ai-dot expense" />
        <span>Expense:</span>
        <strong className="tabular-nums">{formatCurrency(row.expense || 0, currency)}</strong>
      </div>
      <div className="ai-tooltip-row net">
        <span>Net Saved:</span>
        <strong className="tabular-nums">{formatCurrency(row.netSavings || 0, currency)}</strong>
      </div>
    </div>
  );
}

export function AiInsightsDashboard({
  currency = 'INR',
  transactions = [],
  summary = {},
  transactionsVersion = 0,
  isDemoMode = false,
  onOpenChatbot,
  onOpenAddModal,
  onShowToast,
}) {
  const [data, setData] = useState(null);
  const [loading, setLoading] = useState(true);
  const [refreshing, setRefreshing] = useState(false);
  const [error, setError] = useState(null);

  const loadInsights = useCallback(async (forceRefresh = false) => {
    if (isDemoMode) {
      setData(buildOfflineAiInsights(transactions, summary, currency));
      setLoading(false);
      setRefreshing(false);
      setError(null);
      return;
    }

    if (forceRefresh) {
      setRefreshing(true);
    } else {
      setLoading(true);
    }
    setError(null);

    try {
      const response = forceRefresh
        ? await aiService.analyzeExpenses(currency)
        : await aiService.getInsights(currency, false);
      setData(response);
      if (forceRefresh && onShowToast) {
        onShowToast(
          'success',
          response?.aiPowered
            ? 'Spring AI finished analyzing your latest transactions.'
            : 'Financial analysis refreshed from your database.',
          'AI Insights Updated'
        );
      }
    } catch (err) {
      if (err?.status === 0 || err?.status === 404) {
        setData(buildOfflineAiInsights(transactions, summary, currency));
        setError(null);
      } else {
        setError(err?.message || 'Unable to load AI financial insights.');
      }
    } finally {
      setLoading(false);
      setRefreshing(false);
    }
  }, [currency, isDemoMode, onShowToast, summary, transactions]);

  useEffect(() => {
    let active = true;
    if (isDemoMode) {
      Promise.resolve().then(() => {
        if (!active) return;
        setData(buildOfflineAiInsights(transactions, summary, currency));
        setLoading(false);
        setRefreshing(false);
        setError(null);
      });
      return () => {
        active = false;
      };
    }

    aiService
      .getInsights(currency, false)
      .then((response) => {
        if (!active) return;
        setData(response);
        setError(null);
      })
      .catch((err) => {
        if (!active) return;
        if (err?.status === 0 || err?.status === 404) {
          setData(buildOfflineAiInsights(transactions, summary, currency));
          setError(null);
        } else {
          setError(err?.message || 'Unable to load AI financial insights.');
        }
      })
      .finally(() => {
        if (active) {
          setLoading(false);
          setRefreshing(false);
        }
      });

    return () => {
      active = false;
    };
  }, [currency, isDemoMode, summary, transactions, transactionsVersion]);

  const handleRefresh = () => {
    loadInsights(true);
  };

  if (loading) {
    return (
      <div className="ai-dashboard-container animate-fade-in">
        <div className="ai-loading-banner card-surface" role="status" aria-live="polite">
          <progress
            aria-label="Analyzing your transactions with Spring AI"
            className="ai-loading-spinner"
          />
          <div className="ai-loading-text">
            <h3 className="font-serif">Analyzing Your Financial Rhythm...</h3>
            <p>
              Calculating spending patterns, checking anomalies, and generating Spring AI insights from your ledger.
            </p>
          </div>
        </div>

        <div className="ai-skeleton-grid">
          <div className="ai-skeleton-card animate-shimmer" />
          <div className="ai-skeleton-card animate-shimmer" />
          <div className="ai-skeleton-card animate-shimmer" />
          <div className="ai-skeleton-card animate-shimmer" />
        </div>
      </div>
    );
  }

  if (error && !data) {
    return (
      <div className="ai-dashboard-container animate-fade-in">
        <div className="ai-error-card card-surface" role="alert">
          <AlertTriangle size={28} className="ai-error-icon" />
          <h3 className="font-serif">AI Insights Unavailable</h3>
          <p>{error}</p>
          <div className="ai-error-actions">
            <button type="button" className="ai-primary-btn" onClick={() => loadInsights(false)}>
              <RefreshCw size={16} />
              <span>Retry Analysis</span>
            </button>
          </div>
        </div>
      </div>
    );
  }

  const hasData = Boolean(data?.hasData);
  const mom = data?.monthlyComparison;
  const momDelta = mom?.expenseChangePercent;
  const healthScore = Math.max(0, Math.min(100, Number(data?.healthScore || 0)));

  return (
    <div className="ai-dashboard-container animate-fade-in">
      {/* Hero Header */}
      <section className="ai-hero-card card-surface" aria-labelledby="ai-dashboard-heading">
        <div className="ai-hero-content">
          <div className="ai-badge-row">
            <span className="ai-pill-badge">
              <BrainCircuit size={14} />
              <span>Spring AI Personal Finance</span>
            </span>
            <span className={`ai-mode-badge ${data?.aiPowered ? 'live' : 'deterministic'}`}>
              <Sparkles size={12} />
              <span>
                {data?.aiPowered
                  ? 'Live LLM Powered'
                  : data?.aiStatus === 'EMPTY_DATA'
                    ? 'Awaiting Transactions'
                    : 'Deterministic Engine Active'}
              </span>
            </span>
          </div>

          <h2 id="ai-dashboard-heading" className="ai-hero-title font-serif">
            AI Financial Intelligence &amp; Insights
          </h2>
          <p className="ai-hero-subtitle">
            Real-time spending diagnostics, unnecessary expense detection, and smart monthly budgets grounded directly in your database.
          </p>

          <div className="ai-hero-actions">
            <button
              type="button"
              className="ai-primary-btn"
              onClick={handleRefresh}
              disabled={refreshing}
            >
              {refreshing ? (
                <progress aria-label="Refreshing insights" className="ai-inline-spinner" />
              ) : (
                <RefreshCw size={16} />
              )}
              <span>{refreshing ? 'Analyzing...' : 'Regenerate AI Analysis'}</span>
            </button>

            {onOpenChatbot && (
              <button type="button" className="ai-secondary-btn" onClick={onOpenChatbot}>
                <MessageSquareText size={16} />
                <span>Ask AI Assistant</span>
              </button>
            )}
          </div>
        </div>

        <div className="ai-hero-visual">
          <UserAvatar size={78} />
        </div>
      </section>

      {/* Non-fatal notice if LLM key isn't configured or running in Showcase/Offline mode */}
      {hasData && !data?.aiPowered && (
        <div className="ai-notice-banner card-surface" role="status">
          <Lightbulb size={18} className="ai-notice-icon" />
          <span>
            {data?.aiStatus === 'OFFLINE_SMART_ENGINE' ? (
              <>
                Showcase/Offline Smart Analysis active using your displayed transactions. Run the Spring Boot backend locally or set{' '}
                <code>VITE_API_BASE_URL</code> for live Spring AI + MySQL analysis.
              </>
            ) : (
              <>
                Showing verified backend financial calculations &amp; smart rules. Set{' '}
                <code>OPENAI_API_KEY</code> in your environment to enable live generative LLM commentary.
              </>
            )}
          </span>
        </div>
      )}

      {!hasData ? (
        <div className="ai-empty-state card-surface">
          <div className="ai-empty-icon">
            <BrainCircuit size={36} />
          </div>
          <h3 className="font-serif">No Transactions to Analyze Yet</h3>
          <p>
            Add your expenses and income records to unlock AI spending diagnostics, money-leak detection, smart budgets, and personalized coaching.
          </p>
          {onOpenAddModal && (
            <button type="button" className="ai-primary-btn" onClick={onOpenAddModal}>
              <Plus size={16} />
              <span>Add First Transaction</span>
            </button>
          )}
        </div>
      ) : (
        <>
          {/* KPI Highlights Strip */}
          <div className="ai-kpi-grid">
            <div className="ai-kpi-card card-surface accent-terracotta">
              <div className="ai-kpi-label">Biggest Spending Category</div>
              <div className="ai-kpi-value font-serif">
                {data.biggestCategory ? data.biggestCategory.category : 'None'}
              </div>
              <div className="ai-kpi-meta tabular-nums">
                {data.biggestCategory
                  ? `${formatCurrency(data.biggestCategory.totalAmount, currency)} (${data.biggestCategory.percentage}%)`
                  : 'No expenses logged'}
              </div>
            </div>

            <div className="ai-kpi-card card-surface accent-sage">
              <div className="ai-kpi-label">Savings Rate &amp; Net</div>
              <div className="ai-kpi-value font-serif tabular-nums">
                {data.savingsRatePercent}%
              </div>
              <div className="ai-kpi-meta tabular-nums">
                Net Balance: {formatCurrency(data.netBalance, currency)}
              </div>
            </div>

            <div className="ai-kpi-card card-surface accent-lavender">
              <div className="ai-kpi-label">Monthly Spending Change</div>
              <div className="ai-kpi-value font-serif tabular-nums">
                {momDelta !== null && momDelta !== undefined ? (
                  <span className={`ai-delta-inline ${momDelta > 0 ? 'up' : 'down'}`}>
                    {momDelta > 0 ? <TrendingUp size={18} /> : <TrendingDown size={18} />}
                    {momDelta > 0 ? `+${momDelta}%` : `${momDelta}%`}
                  </span>
                ) : (
                  formatCurrency(mom?.currentMonthExpense || 0, currency)
                )}
              </div>
              <div className="ai-kpi-meta">
                {mom?.currentMonthLabel} vs {mom?.previousMonthLabel}
              </div>
            </div>

            <div className="ai-kpi-card card-surface accent-yellow">
              <div className="ai-kpi-label">Potential Monthly Savings</div>
              <div className="ai-kpi-value font-serif tabular-nums text-sage-dark">
                {formatCurrency(data.estimatedMonthlySavingsPotential || 0, currency)}
              </div>
              <div className="ai-kpi-meta">
                Estimated by trimming top discretionary leaks
              </div>
            </div>
          </div>

          {/* Health Summary + Spending Behavior Summary */}
          <div className="ai-summary-grid">
            <div className="ai-health-card card-surface">
              <div className="ai-health-ring-col">
                <div
                  className="ai-progress-ring-wrap"
                  style={{ '--value': healthScore }}
                >
                  <progress
                    value={healthScore}
                    max="100"
                    aria-label="Financial Health Score"
                    aria-valuetext={`${healthScore} out of 100 (${data.healthScoreLabel})`}
                    className="ai-progress-ring"
                  />
                  <div className="ai-progress-ring-center" aria-hidden="true">
                    <span className="ai-score-number font-serif tabular-nums">{healthScore}</span>
                    <span className="ai-score-denom">/100</span>
                  </div>
                </div>
                <span className={`ai-health-pill score-${String(data.healthScoreLabel || '').toLowerCase().replace(/\s+/g, '-')}`}>
                  {data.healthScoreLabel}
                </span>
              </div>

              <div className="ai-health-text-col">
                <div className="ai-section-kicker">
                  <Sparkles size={14} />
                  <span>AI-Generated Financial Health Summary</span>
                </div>
                <h3 className="ai-card-title font-serif">Overall Financial Wellness</h3>
                <p className="ai-narrative-body">{data.financialHealthSummary}</p>

                <div className="ai-behavior-box">
                  <h4 className="ai-sub-label">Spending Behavior Summary</h4>
                  <p className="ai-narrative-body">{data.spendingBehaviorSummary}</p>
                </div>
              </div>
            </div>
          </div>

          {/* Budget Warnings / Unusual Spending Increases */}
          {((data.anomalyAlerts && data.anomalyAlerts.length > 0) ||
            (data.budgetWarnings && data.budgetWarnings.length > 0)) && (
            <div className="ai-alerts-card card-surface" role="region" aria-label="Spending Alerts">
              <div className="ai-card-header-row">
                <div className="ai-header-icon warn">
                  <ShieldAlert size={20} />
                </div>
                <div>
                  <h3 className="ai-card-title font-serif">Unusual Spending &amp; Budget Warnings</h3>
                  <p className="ai-card-subtitle">Automated anomaly checks comparing current pace against your history</p>
                </div>
              </div>

              <div className="ai-alerts-list">
                {data.anomalyAlerts?.map((alert, idx) => (
                  <div key={`anomaly-${idx}`} className={`ai-alert-item severity-${String(alert.severity || 'medium').toLowerCase()}`}>
                    <AlertTriangle size={18} className="ai-alert-icon" />
                    <div className="ai-alert-body">
                      <strong>{alert.title}</strong>
                      <p>{alert.message}</p>
                    </div>
                    {alert.spikePercent != null && (
                      <span className="ai-spike-pill tabular-nums">+{alert.spikePercent}%</span>
                    )}
                  </div>
                ))}

                {data.budgetWarnings?.map((warning, idx) => (
                  <div key={`warn-${idx}`} className="ai-alert-item severity-medium">
                    <Flame size={18} className="ai-alert-icon" />
                    <div className="ai-alert-body">
                      <p>{warning}</p>
                    </div>
                  </div>
                ))}
              </div>
            </div>
          )}

          {/* Charts & Top 5 Categories Row */}
          <div className="ai-charts-grid">
            {/* Monthly Spending Analysis Chart */}
            <div className="ai-panel card-surface">
              <div className="ai-panel-header">
                <div>
                  <h3 className="ai-card-title font-serif">Monthly Spending Analysis</h3>
                  <p className="ai-card-subtitle">
                    {mom?.currentMonthLabel} ({formatCurrency(mom?.currentMonthExpense || 0, currency)}) vs{' '}
                    {mom?.previousMonthLabel} ({formatCurrency(mom?.previousMonthExpense || 0, currency)})
                  </p>
                </div>
              </div>

              <div className="ai-chart-box">
                {data.monthlyTrend && data.monthlyTrend.length > 0 ? (
                  <ResponsiveContainer width="100%" height={260}>
                    <BarChart data={data.monthlyTrend} margin={{ top: 10, right: 10, left: -12, bottom: 0 }}>
                      <CartesianGrid strokeDasharray="3 3" vertical={false} stroke="#EFE4D8" />
                      <XAxis dataKey="label" axisLine={false} tickLine={false} tick={{ fill: '#8B786C', fontSize: 11 }} />
                      <YAxis
                        axisLine={false}
                        tickLine={false}
                        tick={{ fill: '#8B786C', fontSize: 11 }}
                        tickFormatter={(v) => (v >= 1000 ? `${(v / 1000).toFixed(1).replace(/\.0$/, '')}k` : v)}
                      />
                      <Tooltip content={<MonthlyChartTooltip currency={currency} />} />
                      <Bar dataKey="income" name="Income" fill="#A8C995" radius={[8, 8, 0, 0]} maxBarSize={26} />
                      <Bar dataKey="expense" name="Expenses" fill="#F28B50" radius={[8, 8, 0, 0]} maxBarSize={26} />
                    </BarChart>
                  </ResponsiveContainer>
                ) : (
                  <div className="ai-empty-mini">Not enough monthly history yet.</div>
                )}
              </div>
            </div>

            {/* Top 5 Highest Spending Categories */}
            <div className="ai-panel card-surface">
              <div className="ai-panel-header">
                <div>
                  <h3 className="ai-card-title font-serif">Top 5 Highest Spending Categories</h3>
                  <p className="ai-card-subtitle">Ranked by total verified outflows</p>
                </div>
              </div>

              <div className="ai-top-categories-list">
                {data.topCategories && data.topCategories.length > 0 ? (
                  data.topCategories.map((cat, idx) => (
                    <div key={cat.category} className="ai-top-cat-row">
                      <div className="ai-top-cat-rank font-serif tabular-nums">#{idx + 1}</div>
                      <CategoryIcon category={cat.category} type="EXPENSE" size={16} />
                      <div className="ai-top-cat-info">
                        <div className="ai-top-cat-head">
                          <span className="ai-top-cat-name">{cat.category}</span>
                          <span className="ai-top-cat-amt font-serif tabular-nums">
                            {formatCurrency(cat.totalAmount, currency)}
                          </span>
                        </div>
                        <div className="ai-cat-bar-track">
                          <div
                            className="ai-cat-bar-fill"
                            style={{
                              width: `${Math.min(100, cat.percentage)}%`,
                              backgroundColor: CATEGORY_COLORS[idx % CATEGORY_COLORS.length],
                            }}
                          />
                        </div>
                        <div className="ai-top-cat-meta">
                          <span>{cat.percentage}% share • {cat.transactionCount} tx</span>
                          {cat.monthOverMonthChangePercent !== null && cat.monthOverMonthChangePercent !== undefined && (
                            <span className={`ai-mom-tag ${cat.monthOverMonthChangePercent > 0 ? 'up' : 'down'}`}>
                              {cat.monthOverMonthChangePercent > 0 ? '+' : ''}
                              {cat.monthOverMonthChangePercent}% MoM
                            </span>
                          )}
                        </div>
                      </div>
                    </div>
                  ))
                ) : (
                  <div className="ai-empty-mini">No expense categories recorded yet.</div>
                )}
              </div>
            </div>
          </div>

          {/* Unnecessary / Excessive Spending + Money-Wasting Habits & Tips */}
          <div className="ai-insights-two-col">
            {/* Potential Unnecessary Expenses */}
            <div className="ai-panel card-surface">
              <div className="ai-card-header-row">
                <div className="ai-header-icon leak">
                  <Scissors size={20} />
                </div>
                <div>
                  <h3 className="ai-card-title font-serif">Potential Unnecessary Expenses</h3>
                  <p className="ai-card-subtitle">Frequent or discretionary spending that can be trimmed</p>
                </div>
              </div>

              {data.unnecessaryExpenses && data.unnecessaryExpenses.length > 0 ? (
                <div className="ai-leak-list">
                  {data.unnecessaryExpenses.map((item, idx) => (
                    <div key={`${item.title}-${idx}`} className="ai-leak-item">
                      <div className="ai-leak-top">
                        <div>
                          <div className="ai-leak-title">{item.title}</div>
                          <span className="ai-leak-cat">{item.category} • {item.frequency}x</span>
                        </div>
                        <div className="ai-leak-amounts">
                          <span className="ai-leak-spent tabular-nums">{formatCurrency(item.totalAmount, currency)}</span>
                          <span className="ai-leak-save tabular-nums">
                            Save ~{formatCurrency(item.potentialMonthlySavings, currency)}/mo
                          </span>
                        </div>
                      </div>
                      <p className="ai-leak-reason">{item.reason}</p>
                    </div>
                  ))}
                </div>
              ) : (
                <div className="ai-good-job-box">
                  <CheckCircle2 size={20} />
                  <span>No glaring impulsive or frequent money leaks detected in your recent ledger.</span>
                </div>
              )}

              {data.moneyWastingHabits && data.moneyWastingHabits.length > 0 && (
                <div className="ai-bullet-block">
                  <h4 className="ai-sub-label">Identified Spending Habits</h4>
                  <ul className="ai-bullet-list">
                    {data.moneyWastingHabits.map((habit, idx) => (
                      <li key={idx}>{habit}</li>
                    ))}
                  </ul>
                </div>
              )}
            </div>

            {/* Personalized Saving Tips & Reduction Opportunities */}
            <div className="ai-panel card-surface">
              <div className="ai-card-header-row">
                <div className="ai-header-icon save">
                  <PiggyBank size={20} />
                </div>
                <div>
                  <h3 className="ai-card-title font-serif">Personalized Saving Tips</h3>
                  <p className="ai-card-subtitle">Practical ways to cut expenses and boost savings</p>
                </div>
              </div>

              {data.reductionOpportunities && data.reductionOpportunities.length > 0 && (
                <div className="ai-bullet-block">
                  <h4 className="ai-sub-label">Where You Can Reduce Expenses</h4>
                  <ul className="ai-bullet-list accent">
                    {data.reductionOpportunities.map((item, idx) => (
                      <li key={idx}>{item}</li>
                    ))}
                  </ul>
                </div>
              )}

              {data.practicalSavingTips && data.practicalSavingTips.length > 0 && (
                <div className="ai-bullet-block">
                  <h4 className="ai-sub-label">Practical Saving Actions</h4>
                  <ul className="ai-bullet-list sage">
                    {data.practicalSavingTips.map((tip, idx) => (
                      <li key={idx}>{tip}</li>
                    ))}
                  </ul>
                </div>
              )}
            </div>
          </div>

          {/* Smart Budget Recommendations */}
          {data.budgetRecommendations && data.budgetRecommendations.length > 0 && (
            <section className="ai-panel card-surface" aria-labelledby="smart-budgets-heading">
              <div className="ai-card-header-row">
                <div className="ai-header-icon budget">
                  <Target size={20} />
                </div>
                <div>
                  <h3 id="smart-budgets-heading" className="ai-card-title font-serif">
                    Smart Budget Recommendations
                  </h3>
                  <p className="ai-card-subtitle">
                    Realistic monthly category caps calculated from your historical spending rhythm
                  </p>
                </div>
              </div>

              <div className="ai-budget-grid">
                {data.budgetRecommendations.map((rec) => {
                  const statusClass = String(rec.status || 'ON_TRACK').toLowerCase().replace('_', '-');
                  return (
                    <div key={rec.category} className="ai-budget-card">
                      <div className="ai-budget-card-top">
                        <div className="ai-budget-cat-left">
                          <CategoryIcon category={rec.category} type="EXPENSE" size={16} />
                          <span className="ai-budget-cat-name">{rec.category}</span>
                        </div>
                        <span className={`ai-budget-status ${statusClass}`}>
                          {rec.status === 'OVER_BUDGET'
                            ? 'Over Pace'
                            : rec.status === 'WATCH'
                              ? 'Watch'
                              : 'On Track'}
                        </span>
                      </div>

                      <div className="ai-budget-nums">
                        <div>
                          <span className="ai-budget-num-label">Current</span>
                          <strong className="tabular-nums">{formatCurrency(rec.currentMonthlySpend, currency)}</strong>
                        </div>
                        <div>
                          <span className="ai-budget-num-label">Recommended Cap</span>
                          <strong className="tabular-nums text-accent">
                            {formatCurrency(rec.recommendedMonthlyBudget, currency)}
                          </strong>
                        </div>
                        <div>
                          <span className="ai-budget-num-label">Monthly Save</span>
                          <strong className="tabular-nums text-sage-dark">
                            {formatCurrency(rec.potentialSavings, currency)}
                          </strong>
                        </div>
                      </div>

                      <p className="ai-budget-rationale">{rec.rationale}</p>
                    </div>
                  );
                })}
              </div>
            </section>
          )}
        </>
      )}
    </div>
  );
}

export default AiInsightsDashboard;
