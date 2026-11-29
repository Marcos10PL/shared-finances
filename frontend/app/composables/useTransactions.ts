import type { MonthSummary, TransactionOptions, TransactionPage, TransactionQuery } from '~/types'
import type { TransactionInput } from '~/schemas/transaction'

let pageRequest = 0
let summaryRequest = 0

export const useTransactions = () => {
  const api = useApi()
  const { fetchWallets } = useWallets()
  const { showError } = useToasts()

  const walletId = useState<number | null>('transactions:wallet', () => null)
  const page = useState<TransactionPage>('transactions:page', () => ({ items: [], total: 0 }))
  const summary = useState<MonthSummary | null>('transactions:summary', () => null)
  const options = useState<TransactionOptions | null>('transactions:options', () => null)
  const pageLoaded = useState('transactions:page-loaded', () => false)
  const error = useState('transactions:error', () => false)
  const refreshing = useState('transactions:refreshing', () => false)
  const lastQuery = useState<TransactionQuery | null>('transactions:query', () => null)

  const fail = (cause: unknown) => {
    if (getApiErrorCode(cause) === ERROR_CODES.WALLET_NOT_FOUND) {
      if (walletId.value === null) return
      walletId.value = null
      showError('Nie masz już dostępu do tego portfela.')
      fetchWallets()
      return
    }

    error.value = true
  }

  const open = async (id: number) => {
    walletId.value = id
    page.value = { items: [], total: 0 }
    summary.value = null
    options.value = null
    pageLoaded.value = false
    lastQuery.value = null
    error.value = false

    try {
      options.value = await api<TransactionOptions>(`/api/wallets/${id}/filters`)
    } catch (cause) {
      fail(cause)
    }
  }

  const fetchPage = async (query: TransactionQuery, silent = false) => {
    lastQuery.value = query
    if (!silent) pageLoaded.value = false
    const request = ++pageRequest

    try {
      const result = await api<TransactionPage>(`/api/wallets/${walletId.value}/transactions`, {
        query: {
          month: query.month,
          type: query.filters.type ?? undefined,
          categoryIds: query.filters.categoryIds,
          authorIds: query.filters.authorIds,
          sort: query.sort,
          page: query.page,
          size: TRANSACTIONS_PAGE_SIZE
        }
      })
      if (request !== pageRequest) return

      page.value = result
      error.value = false
    } catch (cause) {
      if (request === pageRequest) fail(cause)
    } finally {
      if (request === pageRequest) pageLoaded.value = true
    }
  }

  const fetchSummary = async (month: string, silent = false) => {
    if (!silent) summary.value = null
    const request = ++summaryRequest

    try {
      const result = await api<MonthSummary>(`/api/wallets/${walletId.value}/summary`, {
        query: { month }
      })
      if (request === summaryRequest) summary.value = result
    } catch (cause) {
      if (request === summaryRequest) fail(cause)
    }
  }

  const refresh = async () => {
    if (!lastQuery.value) return

    refreshing.value = true
    await Promise.all([
      fetchPage(lastQuery.value, true),
      fetchSummary(lastQuery.value.month, true),
      fetchWallets()
    ])
    refreshing.value = false
  }

  const toBody = (input: TransactionInput) => ({
    ...input,
    description: input.description || null
  })

  const addTransaction = async (input: TransactionInput) => {
    await api(`/api/wallets/${walletId.value}/transactions`, {
      method: 'POST',
      body: toBody(input)
    })
    await refresh()
  }

  const updateTransaction = async (id: number, input: TransactionInput) => {
    await api(`/api/wallets/${walletId.value}/transactions/${id}`, {
      method: 'PUT',
      body: toBody(input)
    })
    await refresh()
  }

  const removeTransaction = async (id: number) => {
    await api(`/api/wallets/${walletId.value}/transactions/${id}`, { method: 'DELETE' })
    await refresh()
  }

  const reset = () => {
    walletId.value = null
    page.value = { items: [], total: 0 }
    summary.value = null
    options.value = null
    pageLoaded.value = false
    error.value = false
    refreshing.value = false
    lastQuery.value = null
  }

  return {
    page,
    summary,
    options,
    pageLoaded,
    error,
    refreshing,
    open,
    fetchPage,
    fetchSummary,
    addTransaction,
    updateTransaction,
    removeTransaction,
    refresh,
    reset
  }
}
