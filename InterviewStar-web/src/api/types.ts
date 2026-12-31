export type UserRole = 'USER' | 'ADMIN' | 'BAN'

export interface ApiEnvelope<T> {
  code: number
  message: string
  data: T
  traceId?: string
}

export interface Page<T> {
  records: T[]
  total: number
  current: number
  size: number
}

export interface LoginUser {
  id: number
  userAccount?: string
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
  tokenType?: string
  expiresIn?: number
}

export interface UserUpdateMyInput {
  userName?: string
  userAvatar?: string
  userProfile?: string
}

export interface UserEditInput extends UserUpdateMyInput {
  phoneNumber?: string
  email?: string
  grade?: string
  workExperience?: string
  expertiseDirection?: string
}

export interface UserPasswordUpdateInput {
  oldPassword: string
  newPassword: string
  checkPassword: string
}

export interface UserStudyGoal {
  configured: boolean
  targetRole: string
  targetDate?: string | null
  dailyGoal: number
  updatedAt?: string | null
}

export interface UserStudyGoalInput {
  targetRole: string
  targetDate?: string | null
  dailyGoal: number
}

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

export interface UserQuery {
  id?: number
  userAccount?: string
  userName?: string
  userProfile?: string
  userRole?: UserRole | ''
  current: number
  pageSize: number
  sortField?: 'createTime'
  sortOrder?: 'ascend' | 'descend'
}

export interface UserCreateInput {
  userAccount: string
  userName?: string
  userAvatar?: string
  userRole: UserRole
}

export interface UserUpdateInput {
  id: number
  userName?: string
  userAvatar?: string
  userProfile?: string
  userRole: UserRole
}

export type BankScope = 'OFFICIAL' | 'MINE'
export type BankOwnerType = 'SYSTEM' | 'USER'
export type BankVisibility = 'PUBLIC' | 'PRIVATE'
export type BankStatus = 'DRAFT' | 'READY' | 'DISABLED'

export interface QuestionBank {
  id: number
  title: string
  description?: string
  picture?: string
  ownerType: BankOwnerType
  ownerId?: number
  visibility: BankVisibility
  status: BankStatus
  memberOnly?: boolean
  accessible?: boolean
  createTime?: string
  updateTime?: string
}

export interface QuestionBankCreateInput {
  title: string
  description?: string
  picture?: string
  status?: BankStatus
  memberOnly?: boolean
}

export interface QuestionBankUpdateInput {
  title?: string
  description?: string
  picture?: string
  visibility?: BankVisibility
  status?: BankStatus
  memberOnly?: boolean
}

export type QuestionType = 'BASIC' | 'EXPERIENCE' | 'DESIGN' | 'ALGORITHM'
export type QuestionDifficulty = 'EASY' | 'MEDIUM' | 'HARD'

export interface Question {
  id: number
  title: string
  content?: string | null
  answer?: string | null
  questionType: QuestionType
  difficulty: QuestionDifficulty
  ownerType: BankOwnerType
  ownerId?: number
  memberOnly?: boolean
  accessible?: boolean
  tags?: string[]
  skills?: string[]
  tagList?: string[]
  skillList?: string[]
  createTime?: string
  updateTime?: string
}

export interface QuestionInput {
  title: string
  content: string
  answer?: string
  questionType?: QuestionType
  difficulty?: QuestionDifficulty
  tags?: string[]
  skills?: string[]
  tagList?: string[]
  skillList?: string[]
  memberOnly?: boolean
}

export interface QuestionSearchQuery {
  current: number
  pageSize: number
  searchText?: string
  title?: string
  content?: string
  tags?: string[]
  questionBankId?: number
  questionType?: QuestionType
  difficulty?: QuestionDifficulty
}

export type PracticeMasteryCode = 'UNSEEN' | 'MASTERED' | 'FUZZY' | 'REVIEW'

export interface PracticeSummary {
  masteredCount: number
  fuzzyCount: number
  reviewCount: number
  favoriteCount: number
  mistakeCount: number
  noteCount: number
}

export interface QuestionPracticeState {
  questionId: number
  favorited: boolean
  mistake: boolean
  mastery: PracticeMasteryCode
  hasNote: boolean
  updatedAt?: string | null
}

export interface QuestionPracticeDetail extends QuestionPracticeState {
  noteContent: string
}

export interface QuestionPracticeUpdateInput {
  favorited?: boolean
  mistake?: boolean
  mastery?: PracticeMasteryCode
  noteContent?: string
}

export type PracticeCollectionType = 'FAVORITE' | 'MISTAKE'

export interface PracticeCollectionItem {
  questionId: number
  title: string
  difficulty: QuestionDifficulty | string
  questionType: QuestionType | string
  tags?: string[]
  memberOnly?: boolean
  accessible?: boolean
  bankId?: number | null
  favorited: boolean
  mistake: boolean
  mastery: PracticeMasteryCode
  hasNote: boolean
  updatedAt?: string | null
}

export interface PracticeCollectionQuery {
  type: PracticeCollectionType
  keyword?: string
  page?: number
  size?: number
}

export type ImportTaskStatus =
  | 'PENDING'
  | 'EXTRACTING'
  | 'PARSING'
  | 'PERSISTING'
  | 'INDEXING'
  | 'SUCCESS'
  | 'PARTIAL_SUCCESS'
  | 'FAILED'

export interface ImportTask {
  id: number
  questionBankId?: number
  originalFilename?: string
  fileHash?: string
  status: ImportTaskStatus | string
  totalCount?: number
  successCount?: number
  failedCount?: number
  errorSummary?: string
  warningsJson?: string
  modelName?: string
  promptVersion?: string
  llmCallCount?: number
  createdAt?: string
  startedAt?: string
  finishedAt?: string
}

/** 后端 interview_session.status：INIT → PLANNING → INTERVIEWING → EVALUATING → COMPLETED/TERMINATED/INTERRUPTED/FAILED */
export type InterviewStatus =
  | 'INIT'
  | 'CREATED'
  | 'PLANNING'
  | 'INTERVIEWING'
  | 'EVALUATING'
  | 'IN_PROGRESS'
  | 'COMPLETED'
  | 'TERMINATED'
  | 'INTERRUPTED'
  | 'FAILED'

export interface InterviewCreateInput {
  jd: string
  resume: string
  selectedBankIds: number[]
}

export interface InterviewSession {
  id: number
  userId?: number
  status: InterviewStatus | string
  position?: string
  selectedBankIds?: number[]
  errorCode?: string
  modelName?: string
  promptVersion?: string
  createdAt: string
  startedAt?: string
  finishedAt?: string
}

export interface InterviewQuestionSnapshot {
  id: number
  questionNo: number
  sourceQuestionId?: number
  sourceType?: string
  questionSnapshot: string
  type?: string
  difficulty?: string
  skills?: string[]
  answer?: string
  userAnswer?: string
  score?: number
  scoreStatus: string
  feedback?: string
  keyPointsHit?: string[]
  keyPointsMissed?: string[]
  followUpQuestion?: string
  followUpAnswer?: string
  followUpScore?: number
  createdAt?: string
  answeredAt?: string
}

export interface InterviewHistoryItem {
  id: number
  position?: string
  status: InterviewStatus | string
  overallScore?: number
  overallLevel?: string
  questionCount?: number
  errorCode?: string
  createdAt: string
  finishedAt?: string
}

export interface InterviewHistoryParams {
  position?: string
  status?: string
  startDate?: string
  endDate?: string
  page?: number
  size?: number
}

export interface InterviewReport {
  interviewId: number
  overallScore: number
  overallLevel?: string
  dimensionScore?: Record<string, number>
  strengths?: string[]
  weaknesses?: string[]
  report?: {
    summary?: string
    detailed_review?: Array<{
      question_content?: string
      user_answer?: string
      comment?: string
      score?: number
      key_points_hit?: string[]
      key_points_missed?: string[]
    }>
  }
  reviewPlan?: {
    weak_areas?: Array<{
      topic: string
      score: number
      priority: string
    }>
    study_plan?: Array<{
      topic: string
      objective: string
      actions?: string[]
      time_estimate?: string
    }>
    resources?: Array<{
      title: string
      type: string
      url?: string
      desc?: string
    }>
  }
  completedTopics?: string[]
  createdAt: string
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

export type MembershipOrderStatus = 'PENDING' | 'PAID' | 'CLOSED' | 'REFUNDED'

export interface MembershipOrder {
  orderNo: string
  planCode: string
  planName: string
  amountFen: number
  durationDays: number
  channel: 'MOCK' | 'WECHAT' | 'ALIPAY'
  status: MembershipOrderStatus
  createdAt?: string
  paidAt?: string
}

export interface MembershipOrderQuery {
  page?: number
  size?: number
  status?: MembershipOrderStatus | ''
}

export interface AdminOperationLog {
  id: number
  adminId: number
  adminAccount: string
  action: 'CREATE' | 'UPDATE' | 'DELETE' | 'IMPORT'
  resourceType: string
  resourceId?: string
  description: string
  requestMethod: string
  requestPath: string
  resultStatus: 'SUCCESS' | 'FAILED'
  errorMessage?: string
  durationMs: number
  ipAddress?: string
  userAgent?: string
  traceId?: string
  createdAt: string
}

export interface AdminOperationLogQuery {
  current: number
  pageSize: number
  keyword?: string
  adminAccount?: string
  action?: string
  resourceType?: string
  resultStatus?: string
  resourceId?: string
  startDate?: string
  endDate?: string
}

export interface AdminDashboardOverview {
  users: {
    total: number
    active: number
    disabled: number
    admins: number
    vip: number
    expiredVip: number
    banned: number
    newThisMonth: number
  }
  content: {
    totalBanks: number
    officialBanks: number
    personalBanks: number
    readyBanks: number
    draftBanks: number
    memberBanks: number
    totalQuestions: number
    officialQuestions: number
    personalQuestions: number
    memberQuestions: number
    newBanksThisMonth: number
    newQuestionsThisMonth: number
  }
  interviews: {
    total: number
    thisMonth: number
    active: number
    completed: number
    terminated: number
    interrupted: number
    failed: number
    reports: number
    weakPoints: number
  }
  membership: {
    vipUsers: number
    conversionRate: number
    paidOrders: number
    paidOrdersThisMonth: number
    paidRevenueFen: number
    paidRevenueThisMonthFen: number
    pendingOrders: number
  }
  imports: {
    total: number
    processing: number
    success: number
    partialSuccess: number
    failed: number
  }
  audit: {
    total: number
    today: number
    thisMonth: number
    failedToday: number
  }
  platform: {
    freeMonthlyInterviews: number
    memberMonthlyInterviews: number
    registrationGiftDays: number
    mockPaymentEnabled: boolean
  }
  recentOperations: AdminOperationLog[]
  generatedAt: string
}

export type InterviewWsClientMessage =
  | { type: 'start_interview'; interviewId: number }
  | { type: 'answer'; interviewId: number; content: string }
  | { type: 'quit_interview'; interviewId: number }

export interface InterviewWsServerMessage {
  type: 'connected' | 'stage_change' | 'question' | 'score' | 'report' | 'review_plan' | 'error' | 'interview_complete' | string
  interviewId?: number
  stage?: string
  message?: string
  current?: number
  total?: number
  question_num?: number
  content?: string
  score?: number
  feedback?: string
  key_points_hit?: string[]
  key_points_missed?: string[]
  scoreStatus?: string
}
