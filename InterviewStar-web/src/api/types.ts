export interface LoginUser {
  id: number
  userName?: string
  userAvatar?: string
  userProfile?: string
  userRole: UserRole
  phoneNumber?: string
  email?: string
  grade?: string
  workExperience?: string
  expertiseDirection?: string
  memberExpireAt?: string
  token?: string
  expiresIn?: number
}

export type UserRole = 'USER' | 'ADMIN' | 'BAN'

export interface ManagedUser {
  id: number
  userAccount: string
  userName?: string
  userAvatar?: string
  userProfile?: string
  userRole: UserRole
  status: 'ENABLED' | 'DISABLED'
  memberExpireAt?: string
  createTime?: string
}

export interface Page<T> {
  records: T[]
  total: number
  current: number
  size: number
}

export interface QuestionBank {
  id: number
  title: string
  description?: string
  picture?: string
  ownerType: 'SYSTEM' | 'USER'
  ownerId?: number
  visibility: 'PUBLIC' | 'PRIVATE'
  status: 'DRAFT' | 'READY' | 'DISABLED'
  memberOnly?: boolean
  accessible?: boolean
}

export interface Question {
  id: number
  title: string
  content?: string | null
  answer?: string
  questionType: 'BASIC' | 'EXPERIENCE' | 'DESIGN' | 'ALGORITHM'
  difficulty: 'EASY' | 'MEDIUM' | 'HARD'
  ownerType: 'SYSTEM' | 'USER'
  ownerId?: number
  memberOnly?: boolean
  accessible?: boolean
  tagList?: string[]
  skillList?: string[]
}

export interface QuestionInput {
  title: string
  content: string
  answer?: string
  questionType?: string
  difficulty?: string
  tagList?: string[]
  skillList?: string[]
  memberOnly?: boolean
}

export interface ImportTask {
  id: number
  status: string
  totalCount?: number
  successCount?: number
  failedCount?: number
  errorSummary?: string
  warningsJson?: string
}

export interface WeakPoint {
  id: number
  topic: string
  latestScore: number
  hitCount: number
  wrongCount: number
  lastSeen: string
}

export interface MembershipStatus {
  memberActive: boolean
  memberExpireAt?: string
  usageMonth: string
  monthlyInterviewUsed: number
  monthlyInterviewLimit: number
  monthlyInterviewRemaining: number
  memberMonthlyInterviews: number
  unlimited: boolean
  planCode: string
  planName: string
  priceFen: number
  durationDays: number
  mockPaymentEnabled: boolean
}

export interface MembershipOrder {
  orderNo: string
  planCode: string
  planName: string
  amountFen: number
  durationDays: number
  channel: 'MOCK' | 'WECHAT' | 'ALIPAY'
  status: 'PENDING' | 'PAID' | 'CLOSED' | 'REFUNDED'
  createdAt?: string
}
