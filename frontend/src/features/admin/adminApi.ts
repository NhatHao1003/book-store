import { axiosClient } from '../../api/axiosClient';
import type { AccountRow, AiOverview, BookDetail, BookWriteRequest, CatalogOptions, ListParams, OrderDetail, OrderRow, OrderStatus, Page, SyncState } from './adminTypes';

export async function getAdminBooks(params: ListParams, signal?: AbortSignal) { return (await axiosClient.get<Page<BookDetail>>('/admin/books', { params, signal })).data; }
export async function getAdminBook(id: number) { return (await axiosClient.get<BookDetail>(`/admin/books/${id}`)).data; }
export async function getCatalogOptions() { return (await axiosClient.get<CatalogOptions>('/admin/catalog-options')).data; }
export async function saveAdminBook(id: number | null, body: BookWriteRequest) {
  return id === null ? (await axiosClient.post<BookDetail>('/admin/books', body)).data : (await axiosClient.put<BookDetail>(`/admin/books/${id}`, body)).data;
}
export async function getAdminAccounts(params: ListParams, signal?: AbortSignal) { return (await axiosClient.get<Page<AccountRow>>('/admin/accounts', { params, signal })).data; }
export async function setAccountStatus(id: number, status: AccountRow['status']) { return (await axiosClient.put<AccountRow>(`/admin/accounts/${id}/status`, { status })).data; }
export async function getAdminOrders(params: ListParams, signal?: AbortSignal) { return (await axiosClient.get<Page<OrderRow>>('/admin/orders', { params, signal })).data; }
export async function getAdminOrder(id: number) { return (await axiosClient.get<OrderDetail>(`/admin/orders/${id}`)).data; }
export async function transitionOrder(id: number, body: { expectedStatus: OrderStatus; targetStatus: OrderStatus; reason?: string }) { return (await axiosClient.put<OrderDetail>(`/admin/orders/${id}/status`, body)).data; }
export async function getAiOverview() { return (await axiosClient.get<AiOverview>('/admin/ai')).data; }
export async function getVectorSyncState() { return (await axiosClient.get<SyncState>('/admin/ai/vector-sync')).data; }
export async function startVectorSync() { return (await axiosClient.post<SyncState>('/admin/ai/vector-sync')).data; }
