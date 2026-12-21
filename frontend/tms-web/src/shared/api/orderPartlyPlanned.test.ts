import { describe, expect, it } from 'vitest'
import { isPartlyPlanned, type OrderStatus } from './ordersApi'

/** An order with that many of its pallets on trips; its weight and volume are unknown, so they are zero. */
function order(status: OrderStatus, allocatedPallets: number) {
  return { status, allocatedPallets, allocatedWeightKg: 0, allocatedVolumeM3: 0 }
}

describe('isPartlyPlanned', () => {
  it('flags a released order with part of it on a trip', () => {
    expect(isPartlyPlanned(order('READY_FOR_PLANNING', 60))).toBe(true)
  })
  it('does not flag a released order nothing of which is planned', () => {
    expect(isPartlyPlanned(order('READY_FOR_PLANNING', 0))).toBe(false)
  })
  it('does not flag other statuses', () => {
    expect(isPartlyPlanned(order('PLANNED', 100))).toBe(false)
  })
})
