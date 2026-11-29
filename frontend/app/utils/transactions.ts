import type { TransactionFilters } from '~/types'

export const createEmptyFilters = (): TransactionFilters => ({
  type: null,
  categoryIds: [],
  authorIds: []
})

export const countFilters = (filters: TransactionFilters) =>
  (filters.type === null ? 0 : 1) +
  (filters.categoryIds.length > 0 ? 1 : 0) +
  (filters.authorIds.length > 0 ? 1 : 0)

export const getPageCount = (total: number) =>
  Math.max(Math.ceil(total / TRANSACTIONS_PAGE_SIZE), 1)
