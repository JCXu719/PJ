import * as mock from './service.mock'
import * as real from './service.real'

const useMock = import.meta.env.VITE_USE_MOCK !== 'false'
const impl = useMock ? mock : real

export const isRoomBlocked = (...args) => impl.isRoomBlocked?.(...args) ?? false
export const getOccupiedSeatIds = (...args) => impl.getOccupiedSeatIds(...args)
export const refreshOccupiedSeats = (...args) => impl.refreshOccupiedSeats(...args)
export const getCheckinCode = (...args) => impl.getCheckinCode(...args)
export const refreshCheckinCode = (...args) => impl.refreshCheckinCode(...args)
export const listBookings = (...args) => impl.listBookings(...args)
export const listAllBookings = (...args) => impl.listAllBookings(...args)
export const createBooking = (...args) => impl.createBooking(...args)
export const cancelBooking = (...args) => impl.cancelBooking(...args)
export const cancelByAdmin = (...args) => impl.cancelByAdmin(...args)
export const checkinBooking = (...args) => impl.checkinBooking(...args)
export const getCreditInfo = (...args) => impl.getCreditInfo(...args)
export const getStats = (...args) => impl.getStats(...args)
export const listViolations = (...args) => impl.listViolations(...args)
export const correctViolation = (...args) => impl.correctViolation(...args)
