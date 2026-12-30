import { apiRequest } from './client'
import type { MembershipOrder, MembershipOrderQuery, MembershipStatus, Page } from './types'

export async function getMembershipStatus(): Promise<MembershipStatus> {
  return apiRequest<MembershipStatus>('/membership/me')
}

export async function listMembershipOrders(
  params: MembershipOrderQuery = {},
): Promise<Page<MembershipOrder>> {
  const query = new URLSearchParams()
  if (params.page) query.set('page', String(params.page))
  if (params.size) query.set('size', String(params.size))
  if (params.status) query.set('status', params.status)
  const qs = query.toString()
  return apiRequest<Page<MembershipOrder>>(`/membership/orders${qs ? `?${qs}` : ''}`)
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
