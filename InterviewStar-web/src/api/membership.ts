import { apiRequest } from './client'
import type { MembershipOrder, MembershipStatus } from './types'

export async function getMembershipStatus() {
  return apiRequest<MembershipStatus>('/membership/me')
}

export async function createMembershipOrder(planCode: string) {
  return apiRequest<MembershipOrder>('/membership/orders', {
    method: 'POST',
    body: JSON.stringify({ planCode }),
  })
}

export async function mockPayMembershipOrder(orderNo: string) {
  return apiRequest<MembershipStatus>(`/membership/orders/${orderNo}/mock-pay`, {
    method: 'POST',
  })
}
