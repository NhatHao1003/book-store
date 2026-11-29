import { axiosClient } from '../../api/axiosClient';

export type SalesSummary = {
  revenue: number; completedOrders: number; unitsSold: number;
  averageOrderValue: number; discounts: number; shippingFees: number;
};
export type DailySales = { day: string; revenue: number; completedOrders: number };
export type StoreStatistics = {
  from: string; to: string; timezone: string; previousFrom: string; previousTo: string;
  summary: SalesSummary; previousSummary: SalesSummary; daily: DailySales[];
  topBooks: { bookId: number; title: string; quantity: number; orderCount: number; grossSales: number; stock: number | null }[];
  orders: { createdOrders: number; pendingOrders: number; confirmedOrders: number; shippingOrders: number;
    deliveredOrders: number; cancelledOrders: number; unpaidOrders: number; unpaidAmount: number };
  payments: { paidOrders: number; collectedAmount: number; codAmount: number; sepayAmount: number };
  overduePendingOrders: number;
  dataQuality: { undatedCompletedOrders: number; undatedPaidOrders: number };
};

export async function getStoreStatistics(from: string, to: string, top: number, signal?: AbortSignal) {
  return (await axiosClient.get<StoreStatistics>('/admin/statistics', { params: { from, to, top }, signal })).data;
}
