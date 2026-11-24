import { describe, expect, it } from 'vitest';
import { asBook, type BookResponse } from './contracts';

describe('Catalog API adapter', () => {
  it('keeps real database pricing, stock and cover URL without demo replacement', () => {
    const dto: BookResponse = {
      id: 84,
      title: 'Hai số phận',
      author: 'Jeffrey Archer',
      publisher: 'NXB Trẻ',
      category: 'Văn học',
      categoryId: 6,
      price: 202000,
      originalPrice: 295000,
      stock: 92,
      coverUrl: 'https://example.test/book.png',
      rating: 4.8,
      reviewCount: 3,
      description: 'Sách thật',
      bestseller: true,
      newRelease: false,
    };
    const book = asBook(dto);
    expect(book.price).toBe(202000);
    expect(book.stock).toBe(92);
    expect(book.coverUrl).toBe(dto.coverUrl);
    expect(book.author).toBe(dto.author);
  });
  it('handles missing author and publisher without losing a catalog item', () => {
    const dto: BookResponse = {
      id: 1,
      title: 'Sách',
      author: null,
      publisher: null,
      category: 'Sách',
      categoryId: 1,
      price: 10000,
      originalPrice: 10000,
      stock: 0,
      coverUrl: '',
      rating: 0,
      reviewCount: 3,
      description: '',
      bestseller: false,
      newRelease: false,
    };
    expect(asBook(dto).author).toBe('Đang cập nhật');
    expect(asBook(dto).stock).toBe(0);
  });
});
