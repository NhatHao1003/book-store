export interface Review {
  id: number;
  displayName: string;
  rating: number;
  comment: string;
  verifiedPurchase: boolean;
  createdAt: string;
  updatedAt: string;
}
export interface MyReview extends Review { status: 'VISIBLE' | 'HIDDEN'; version: number }
export interface ReviewPage {
  items: Review[]; page: number; size: number; totalElements: number; totalPages: number;
  summary: { averageRating: number | null; reviewCount: number; starCounts: Record<string, number> };
}
export interface ReviewInput { rating: number; comment: string; version?: number }
export interface AdminReview {
  id: number; bookId: number; bookTitle: string; displayName: string; rating: number;
  comment: string; status: 'VISIBLE' | 'HIDDEN'; moderationReason: string | null; version: number;
}
export interface AdminReviewPage { items: AdminReview[]; page: number; size: number; totalElements: number; totalPages: number }
