import { useEffect, type ReactNode } from 'react'
import { Navigate, Route, Routes } from 'react-router-dom'
import { AppLayout } from './components/AppLayout'
import { LoginPage } from './features/auth/LoginPage'
import { BanksPage } from './features/question-bank/QuestionBankPages'
import { AdminBanksPage } from './features/question-bank/AdminBankPages'
import { BankDetailPage } from './features/question-bank/BankDetailPage'
import { QuestionPracticePage } from './features/practice/QuestionCard'
import { ProfilePage } from './features/profile/ProfilePage'
import { AdminUsersPage } from './features/users/AdminUsersPage'
import { InterviewSetup } from './features/interview/InterviewSetup'
import { InterviewRoom } from './features/interview/InterviewRoom'
import { InterviewHistoryPage } from './features/interview/InterviewHistoryPage'
import { ReportPage } from './features/report/ReportPage'
import { MembershipPage } from './features/membership/MembershipPage'
import { SystemOverviewPage } from './features/admin/SystemOverviewPage'
import { AdminOperationLogsPage } from './features/admin/AdminOperationLogsPage'
import { getCurrentUser } from './api/platformAuth'
import { useAuthStore } from './auth/authStore'

function AdminOnly({ children }: { children: ReactNode }) {
  const user = useAuthStore((state) => state.user)
  if (!user) return <p className="muted">正在验证管理员权限…</p>
  if (user.userRole !== 'ADMIN') return <Navigate to="/banks" replace />
  return children
}

export default function App() {
  const token = useAuthStore((state) => state.token)
  const user = useAuthStore((state) => state.user)
  const setUser = useAuthStore((state) => state.setUser)

  useEffect(() => {
    if (token && !user) {
      void getCurrentUser().then(setUser).catch(() => undefined)
    }
  }, [token, user, setUser])

  if (!token) return <LoginPage />

  return (
    <Routes>
      <Route element={<AppLayout />}>
        <Route path="/" element={<Navigate to="/banks" replace />} />
        <Route path="/banks" element={<BanksPage />} />
        <Route path="/my/banks" element={<BanksPage mine />} />
        <Route path="/admin" element={<AdminOnly><Navigate to="/admin/dashboard" replace /></AdminOnly>} />
        <Route path="/admin/dashboard" element={<AdminOnly><SystemOverviewPage /></AdminOnly>} />
        <Route path="/admin/banks" element={<AdminOnly><AdminBanksPage /></AdminOnly>} />
        <Route path="/admin/questions" element={<AdminOnly><AdminBanksPage /></AdminOnly>} />
        <Route path="/admin/users" element={<AdminOnly><AdminUsersPage /></AdminOnly>} />
        <Route path="/admin/audit-logs" element={<AdminOnly><AdminOperationLogsPage /></AdminOnly>} />
        <Route path="/banks/:id" element={<BankDetailPage />} />
        <Route path="/my/banks/:id" element={<BankDetailPage />} />
        <Route path="/practice/question/:id" element={<QuestionPracticePage />} />
        <Route path="/profile" element={<ProfilePage />} />
        <Route path="/membership" element={<MembershipPage />} />
        <Route path="/interviews" element={<InterviewHistoryPage />} />
        <Route path="/interviews/new" element={<InterviewSetup />} />
        <Route path="/interviews/:id" element={<InterviewRoom />} />
        <Route path="/interviews/:id/report" element={<ReportPage />} />
        <Route path="*" element={<Navigate to="/banks" replace />} />
      </Route>
    </Routes>
  )
}
