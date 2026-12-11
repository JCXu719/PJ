import * as mock from './service.mock'
import * as real from './service.real'

const useMock = import.meta.env.VITE_USE_MOCK !== 'false'
const impl = useMock ? mock : real

export const OPEN = ['PENDING_APPROVAL', 'RESOURCE_CONFIRMING', 'APPROVED']

export const flowPreview = (...args) => impl.flowPreview(...args)
export const refreshFlowPreview = (...args) => impl.refreshFlowPreview(...args)
export const listMyApplications = (...args) => impl.listMyApplications(...args)
export const listAllApplications = (...args) => impl.listAllApplications(...args)
export const listPendingForRole = (...args) => impl.listPendingForRole(...args)
export const approveApplication = (...args) => impl.approveApplication(...args)
export const rejectApplication = (...args) => impl.rejectApplication(...args)
export const cancelApplication = (...args) => impl.cancelApplication(...args)
export const createApplication = (...args) => impl.createApplication(...args)
export const listRules = (...args) => impl.listRules(...args)
export const saveRule = (...args) => impl.saveRule(...args)
export const toggleRule = (...args) => impl.toggleRule(...args)
export const statsOverview = (...args) => impl.statsOverview(...args)
