import { ref } from 'vue'
import * as mock from './service.mock'
import * as real from './service.real'

const useMock = import.meta.env.VITE_USE_MOCK !== 'false'
const impl = useMock ? mock : real

export const isMock = useMock
export const FAULT_TYPES = [...mock.FAULT_TYPES, '桌椅家具']
export const getTicket = (ticket) => useMock ? Promise.resolve(ticket) : real.getTicket(ticket.id)
export const listAcceptanceTickets = () => useMock ? mock.listAllTickets() : real.listAcceptanceTickets()
export const listRepairRooms = real.listRooms
export const listRepairSeats = real.listSeats
export const uploadAttachment = real.uploadAttachment
export const downloadAttachment = real.downloadAttachment
export const takeOverAcceptance = real.takeOverAcceptance
export const workers = ref(useMock ? mock.workers : [])

export async function loadWorkers() {
  const list = await impl.listWorkers()
  workers.value = list
  return list
}

export const listAllTickets = (...args) => impl.listAllTickets(...args)
export const listMyTickets = (...args) => impl.listMyTickets(...args)
export const listWorkerTickets = (...args) => impl.listWorkerTickets(...args)
export const createTicket = (...args) => impl.createTicket(...args)
export const assignTicket = (...args) => impl.assignTicket(...args)
export const startRepair = (...args) => impl.startRepair(...args)
export const addProgress = (...args) => impl.addProgress(...args)
export const submitCompletion = (...args) => impl.submitCompletion(...args)
export const acceptTicket = (...args) => impl.acceptTicket(...args)
export const cancelTicket = (...args) => impl.cancelTicket(...args)
export const evaluateTicket = (...args) => impl.evaluateTicket(...args)
export const ticketStats = (...args) => impl.ticketStats(...args)
