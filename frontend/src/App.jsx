import React, { useState } from 'react';
import { useTransactions } from './hooks/useTransactions';
import Header from './components/common/Header';
import Sidebar from './components/common/Sidebar';
import MobileNav from './components/common/MobileNav';
import Toast from './components/common/Toast';
import ConfirmModal from './components/common/ConfirmModal';
import { SummaryCardsSkeleton } from './components/common/Skeleton';
import { UserAvatar } from './components/common/UserAvatar';

// Spendl Dashboard Views
import HeroBanner from './components/dashboard/HeroBanner';
import SummaryCards from './components/dashboard/SummaryCards';
import MiddleOverviewRow from './components/dashboard/MiddleOverviewRow';
import BottomWidgetsRow from './components/dashboard/BottomWidgetsRow';

// Pages
import TransactionTable from './components/transactions/TransactionTable';
import TransactionModal from './components/transactions/TransactionModal';
import AnalyticsDeepDive from './components/analytics/AnalyticsDeepDive';
import BudgetsView from './components/budgets/BudgetsView';
import SettingsView from './components/settings/SettingsView';
import StudentSurvivalDashboard from './components/survival/StudentSurvivalDashboard';
import AllowanceTopUpModal from './components/survival/AllowanceTopUpModal';
import allowanceService from './services/allowanceService';

// Dedicated Gamified Views
import SavingsGoalsView from './components/goals/SavingsGoalsView';
import WhatIfSimulatorView from './components/simulator/WhatIfSimulatorView';
import MoneyJournalView from './components/journal/MoneyJournalView';
import AiInsightsDashboard from './components/ai/AiInsightsDashboard';
import AiAssistantChatbot from './components/ai/AiAssistantChatbot';

import { formatAmountWithSign, formatCurrency } from './utils/currency';
import './App.css';

export function App() {
  const {
    transactions,
    summary,
    loading,
    isBackendHealthy,
    isDemoMode,
    setDemoMode,
    currency,
    setCurrency,
    addTransaction,
    updateTransaction,
    deleteTransaction,
  } = useTransactions();

  const [activeTab, setActiveTab] = useState('dashboard');
  const [searchQuery, setSearchQuery] = useState('');
  const [isModalOpen, setIsModalOpen] = useState(false);
  const [modalInitialData, setModalInitialData] = useState(null);
  const [isTopUpOpen, setIsTopUpOpen] = useState(false);
  const [isChatOpen, setIsChatOpen] = useState(false);

  // Delete confirmation modal state
  const [deleteTarget, setDeleteTarget] = useState(null);
  const [isDeleting, setIsDeleting] = useState(false);

  // Toast notification state
  const [toast, setToast] = useState(null);

  const showToast = (type, message, title = '') => {
    setToast({ type, message, title });
  };

  const handleOpenAddModal = () => {
    setModalInitialData(null);
    setIsModalOpen(true);
  };

  const handleOpenEditModal = (transaction) => {
    setModalInitialData(transaction);
    setIsModalOpen(true);
  };

  const handleCloseModal = () => {
    setIsModalOpen(false);
    setModalInitialData(null);
  };

  // Submit handler for both Create and Update
  const handleModalSubmit = async (formData, id) => {
    if (id) {
      await updateTransaction(id, formData);
      showToast('success', `"${formData.title}" updated in your database.`, 'Transaction Updated');
    } else {
      await addTransaction(formData);
      showToast('success', `"${formData.title}" saved to your Spring Boot ledger.`, 'Transaction Recorded');
    }
  };

  // Top-up handler for quick "Add Money"
  const handleTopUpSubmit = async (cycleId, topUpData) => {
    await allowanceService.addTopUp(cycleId, topUpData);
    showToast('success', `Added ${formatCurrency(topUpData.amount, currency)} to your allowance!`, 'Allowance Top-up Recorded');
  };

  // Delete initiation
  const handleRequestDelete = (transaction) => {
    setDeleteTarget(transaction);
  };

  // Delete confirmation execution
  const handleConfirmDelete = async () => {
    if (!deleteTarget) return;
    setIsDeleting(true);
    try {
      await deleteTransaction(deleteTarget.id);
      showToast('success', `"${deleteTarget.title}" was removed from MySQL.`, 'Transaction Deleted');
      setDeleteTarget(null);
    } catch (err) {
      showToast('error', err.message || 'Failed to delete transaction.', 'Delete Error');
    } finally {
      setIsDeleting(false);
    }
  };

  return (
    <div className="app-container">
      {/* Desktop Fixed Left Sidebar */}
      <Sidebar
        activeTab={activeTab}
        onSelectTab={setActiveTab}
        transactionCount={transactions.length}
      />

      {/* Main Content Area */}
      <div className="app-main">
        {/* Sticky Top Header */}
        <Header
          onOpenAddModal={handleOpenAddModal}
          onNavigateAiInsights={() => setActiveTab('ai-insights')}
          isBackendHealthy={isBackendHealthy}
          searchQuery={searchQuery}
          onSearchChange={(q) => {
            setSearchQuery(q);
            if (q.trim() && activeTab !== 'transactions') {
              setActiveTab('transactions');
            }
          }}
          activeTab={activeTab}
        />

        <main className="app-content">
          {/* Tab 1: Dashboard */}
          {activeTab === 'dashboard' && (
            <div className="tab-dashboard animate-fade-in">
              <HeroBanner
                totalTransactions={transactions.length}
                balance={summary.balance}
                currency={currency}
              />

              {loading ? (
                <SummaryCardsSkeleton />
              ) : (
                <SummaryCards
                  summary={summary}
                  currency={currency}
                />
              )}

              {/* Middle Section: Spending Overview Donut & Bar + Student Survival Teaser */}
              <MiddleOverviewRow
                transactions={transactions}
                currency={currency}
                onNavigateSurvival={() => setActiveTab('survival')}
              />

              {/* Bottom Section: Recent Transactions + Quick Actions 2x2 */}
              <BottomWidgetsRow
                transactions={transactions}
                currency={currency}
                onViewAll={() => setActiveTab('transactions')}
                onOpenAddExpense={handleOpenAddModal}
                onNavigateBudgets={() => setActiveTab('budgets')}
                onNavigateGoals={() => setActiveTab('goals')}
                onOpenAddMoney={() => setIsTopUpOpen(true)}
              />
            </div>
          )}

          {/* Tab 2: Transactions Page */}
          {activeTab === 'transactions' && (
            <div className="tab-transactions animate-fade-in">
              <div className="page-hero-banner card-surface">
                <div className="page-hero-text">
                  <span className="page-hero-badge">Verified Ledger</span>
                  <h2 className="page-hero-title font-serif">Transactions Ledger</h2>
                  <p className="page-hero-subtitle">
                    Browse, search, filter, edit, and delete your verified database records.
                  </p>
                </div>
                <div className="page-hero-avatar">
                  <UserAvatar size={76} />
                </div>
              </div>

              <TransactionTable
                transactions={transactions}
                currency={currency}
                searchQuery={searchQuery}
                onSearchChange={setSearchQuery}
                onOpenAddModal={handleOpenAddModal}
                onEdit={handleOpenEditModal}
                onDelete={handleRequestDelete}
              />
            </div>
          )}

          {/* Tab 3: AI Insights Dashboard */}
          {activeTab === 'ai-insights' && (
            <div className="tab-ai-insights animate-fade-in">
              <AiInsightsDashboard
                currency={currency}
                transactions={transactions}
                summary={summary}
                transactionsVersion={`${transactions.length}:${summary.totalExpenses}:${summary.totalIncome}`}
                isDemoMode={isDemoMode}
                onOpenChatbot={() => setIsChatOpen(true)}
                onOpenAddModal={handleOpenAddModal}
                onShowToast={showToast}
              />
            </div>
          )}

          {/* Tab 4: Student Survival Mode */}
          {activeTab === 'survival' && (
            <div className="tab-survival animate-fade-in">
              <StudentSurvivalDashboard
                currency={currency}
                onShowToast={showToast}
                transactions={transactions}
                transactionsVersion={transactions.length}
              />
            </div>
          )}

          {/* Tab 4: Analytics Page */}
          {activeTab === 'analytics' && (
            <div className="tab-analytics animate-fade-in">
              <AnalyticsDeepDive
                transactions={transactions}
                summary={summary}
                currency={currency}
              />
            </div>
          )}

          {/* Tab 5: Budgets Page */}
          {activeTab === 'budgets' && (
            <div className="tab-budgets animate-fade-in">
              <BudgetsView
                summary={summary}
                transactions={transactions}
                currency={currency}
              />
            </div>
          )}

          {/* Tab 6: Savings Goals Page */}
          {activeTab === 'goals' && (
            <div className="tab-goals animate-fade-in">
              <SavingsGoalsView
                currency={currency}
                onShowToast={showToast}
              />
            </div>
          )}

          {/* Tab 7: What If Simulator */}
          {activeTab === 'simulator' && (
            <div className="tab-simulator animate-fade-in">
              <WhatIfSimulatorView
                currency={currency}
              />
            </div>
          )}

          {/* Tab 8: Money Journal */}
          {activeTab === 'journal' && (
            <div className="tab-journal animate-fade-in">
              <MoneyJournalView
                onShowToast={showToast}
              />
            </div>
          )}

          {/* Tab 9: Settings Page */}
          {activeTab === 'settings' && (
            <div className="tab-settings animate-fade-in">
              <SettingsView
                currency={currency}
                onCurrencyChange={setCurrency}
                isDemoMode={isDemoMode}
                setDemoMode={setDemoMode}
              />
            </div>
          )}
        </main>
      </div>

      {/* Mobile Bottom Navigation */}
      <MobileNav
        activeTab={activeTab}
        onSelectTab={setActiveTab}
        onOpenAddModal={handleOpenAddModal}
      />

      {/* Add / Edit Transaction Modal */}
      <TransactionModal
        isOpen={isModalOpen}
        onClose={handleCloseModal}
        onSubmit={handleModalSubmit}
        initialData={modalInitialData}
        currency={currency}
        onCurrencyChange={setCurrency}
      />

      {/* Add Money / Top-up Modal */}
      <AllowanceTopUpModal
        isOpen={isTopUpOpen}
        onClose={() => setIsTopUpOpen(false)}
        onSubmit={handleTopUpSubmit}
        cycleId={null}
        currency={currency}
      />

      {/* Delete Confirmation Dialog */}
      <ConfirmModal
        isOpen={Boolean(deleteTarget)}
        title="Delete Transaction"
        message="Are you sure you want to delete this transaction from your Spring Boot database? This cannot be undone."
        transactionTitle={deleteTarget?.title}
        amountText={
          deleteTarget
            ? formatAmountWithSign(deleteTarget.amount, deleteTarget.type, currency)
            : ''
        }
        isDeleting={isDeleting}
        onConfirm={handleConfirmDelete}
        onCancel={() => setDeleteTarget(null)}
      />

      {/* Toast Alert Notification */}
      <Toast toast={toast} onClose={() => setToast(null)} />

      {/* Global Interactive AI Financial Assistant Chatbot */}
      <AiAssistantChatbot
        isOpen={isChatOpen}
        onToggle={() => setIsChatOpen((prev) => !prev)}
        onClose={() => setIsChatOpen(false)}
        currency={currency}
        transactions={transactions}
        summary={summary}
        isDemoMode={isDemoMode}
        onNavigateInsights={() => setActiveTab('ai-insights')}
      />
    </div>
  );
}

export default App;
