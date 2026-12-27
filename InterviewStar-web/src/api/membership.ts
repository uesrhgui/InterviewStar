import { apiRequest } from './client'
import type { MembershipOrder, MembershipStatus } from './types'

export async function getMembershipStatus(): Promise<MembershipStatus> {
  return apiRequest<MembershipStatus>('/membership/me')
}

export async function createMembershipOrder(planCode = 'monthly'): Promise<MembershipOrder> {
  return apiRequest<MembershipOrder>('/membership/orders', {
    method: 'POST',
    body: JSON.stringify({ planCode }),
  })
}

export async function mockPayMembershipOrder(orderNo: string): Promise<MembershipStatus> {
  return apiRequest<MembershipStatus>(`/membership/orders/${orderNo}/mock-pay`, {
    method: 'POST',
  })
}
