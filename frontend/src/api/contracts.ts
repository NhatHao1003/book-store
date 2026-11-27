import type { Book } from '../types/book';

export interface BookResponse {
  id: number;
  title: string;
  author: string | null;
  publisher: string | null;
  category: string;
  categoryId: number;
  price: number;
  originalPrice: number;
  stock: number;
  coverUrl: string;
  rating: number;
  reviewCount: number;
  description: string;
  bestseller: boolean;
  newRelease: boolean;
}

export interface Category {
  id: number;
  name: string;
  slug: string;
}

export interface Page<T> {
  items: T[];
  page: number;
  size: number;
  totalItems: number;
  totalPages: number;
}

export type { CatalogResponse as BookSearchPage } from '../features/search/searchTypes';

export interface Cart {
  items: {
    book: BookResponse;
    quantity: number;
    lineTotal: number;
    available: boolean;
  }[];
  count: number;
  subtotal: number;
  shippingFee: number;
  discountAmount: number;
  total: number;
  promotionCode: string | null;
  freeShippingThreshold: number;
}

export interface CartMergeResponse {
  cart: Cart;
  mergeKey: string;
  mergedBookCount: number;
  skippedItems: {
    bookId: number;
    title: string | null;
    guestQuantity: number;
    reason: string;
  }[];
}

export interface AvailableVoucher {
  id: number;
  code: string;
  name: string;
  discountType: string;
  discountValue: number;
  minOrderValue: number;
  maxDiscountAmount: number | null;
  endAt: string;
  eligible: boolean;
  reasonCode: string | null;
  missingAmount: number;
  discountAmount: number;
}

export interface OrderReceipt {
  id: number;
  code: string;
  receiverName: string;
  receiverPhone?: string;
  shippingAddress?: string;
  note?: string | null;
  count: number;
  subtotal: number;
  discountAmount: number;
  shippingFee: number;
  total: number;
  status: string;
  paymentStatus: string;
  paymentMethod: string;
  createdAt: string;
  items: {
    bookId: number;
    bookTitle: string;
    quantity: number;
    unitPrice: number;
    lineTotal: number;
  }[];
}

export const asBook = (book: BookResponse): Book => {
  const colors = [
    '#78380f',
    '#202b59',
    '#064e3b',
    '#162337',
    '#94460f',
    '#294a62',
  ];
  return {
    ...book,
    author: book.author ?? 'Đang cập nhật',
    subtitle: book.publisher ?? '',
    color: colors[(book.categoryId - 1) % colors.length],
    accent: '#ffdc89',
    rating: String(book.rating),
    tag: book.newRelease
      ? 'Sách mới'
      : book.bestseller
        ? 'Bestseller'
        : 'Tuyển chọn',
  };
};
