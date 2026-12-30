import * as mock from './service.mock'
import * as real from './service.real'

const useMock = import.meta.env.VITE_USE_MOCK !== 'false'
const impl = useMock ? mock : real


export const listMyApplications = (...args) => impl.listMyApplications(...args)
export const listAllApplications = (...args) => impl.listAllApplications(...args)
export const statsOverview = (...args) => impl.statsOverview(...args)
