import type { Page } from '../../api/contracts';
export type { Page };
export interface ListParams { q?: string; status?: string; categoryId?: number; from?: string; to?: string; page: number; size: number }
export interface CategoryWriteRequest { name: string; slug: string }
export interface CategoryRow extends CategoryWriteRequest { id: number; bookCount: number }
export interface PromotionUpdateRequest { name: string; discountValue: number; minOrderValue: number; maxDiscountAmount: number; usageLimit: number; startAt: string; endAt: string; active: boolean }
export interface PromotionCreateRequest extends PromotionUpdateRequest { code: string }
export interface PromotionRow extends Omit<PromotionCreateRequest, 'maxDiscountAmount'> { id: number; discountType: string; maxDiscountAmount: number | null; usedCount: number; status: string }
export interface BookWriteRequest {
  title: string; categoryId: number; authorId: number | null; publisherId: number | null;
  price: number; originalPrice: number; stock: number; coverUrl: string; description: string | null;
  bestseller: boolean; newRelease: boolean; status: 'ACTIVE' | 'INACTIVE'; version: number | null;
}
export interface BookDetail extends BookWriteRequest { id: number; author: string | null; category: string | null }
export interface Option { id: number; name: string }
export interface CatalogOptions { categories: Option[]; authors: Option[]; publishers: Option[] }
export interface AccountRow { id: number; fullName: string; email: string; phone: string; address: string | null; status: 'PENDING_VERIFICATION' | 'ACTIVE' | 'BLOCKED' }
export type OrderStatus = 'PENDING' | 'CONFIRMED' | 'SHIPPING' | 'DELIVERED' | 'CANCELLED';
export interface OrderRow { id: number; code: string; receiverName: string; total: number; status: OrderStatus; paymentStatus: string; paymentMethod: string; createdAt: string }
export interface OrderItem { bookId: number; bookTitle: string; unitPrice: number; quantity: number; lineTotal: number }
export interface OrderHistory { status: OrderStatus; changedBy: number | null; changedByName: string | null; changedAt: string; note: string | null }
export interface OrderDetail {
  order: OrderRow & { count: number; subtotal: number; discountAmount: number; shippingFee: number; items: OrderItem[] };
  email: string; receiverPhone: string; shippingAddress: string; note: string | null; history: OrderHistory[];
}
export interface LastOperation { status: 'NEVER' | 'SUCCEEDED' | 'ERROR'; at: string | null; errorCode: string | null }
export interface AiFeature { id: string; provider: string; model: string; dimensions: number | null; enabled: boolean; configured: boolean; initialized: boolean; lastOperation: LastOperation }
export interface VectorInspection {
  available: boolean; checkedAt: string; activeBooks: number | null; totalVectors: number | null; activeVectors: number | null;
  matchedBooks: number | null; missingBooks: number | null; staleBooks: number | null; extraVectors: number | null; errorCode: string | null;
}
export interface SyncState { status: 'IDLE' | 'QUEUED' | 'RUNNING' | 'SUCCEEDED' | 'ERROR'; queuedBooks: number; processedBooks: number; changedBooks: number; startedAt: string | null; finishedAt: string | null; errorCode: string | null }
export interface AiOverview { features: AiFeature[]; vectors: VectorInspection; synchronization: SyncState }
